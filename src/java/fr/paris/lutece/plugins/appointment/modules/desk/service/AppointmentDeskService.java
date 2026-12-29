/*
 * Copyright (c) 2002-2022, City of Paris
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 *  1. Redistributions of source code must retain the above copyright notice
 *     and the following disclaimer.
 *
 *  2. Redistributions in binary form must reproduce the above copyright notice
 *     and the following disclaimer in the documentation and/or other materials
 *     provided with the distribution.
 *
 *  3. Neither the name of 'Mairie de Paris' nor 'Lutece' nor the names of its
 *     contributors may be used to endorse or promote products derived from
 *     this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 *
 * License 1.0
 */
package fr.paris.lutece.plugins.appointment.modules.desk.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;

import fr.paris.lutece.plugins.appointment.business.planning.ClosingDay;
import fr.paris.lutece.plugins.appointment.business.planning.WeekDefinition;
import fr.paris.lutece.plugins.appointment.business.rule.ReservationRule;
import fr.paris.lutece.plugins.appointment.business.slot.Slot;
import fr.paris.lutece.plugins.appointment.business.slot.SlotHome;
import fr.paris.lutece.plugins.appointment.exception.SlotFullException;
import fr.paris.lutece.plugins.appointment.modules.desk.util.IncrementSlot;
import fr.paris.lutece.plugins.appointment.modules.desk.util.IncrementingType;
import fr.paris.lutece.plugins.appointment.service.ClosingDayService;
import fr.paris.lutece.plugins.appointment.service.ReservationRuleService;
import fr.paris.lutece.plugins.appointment.service.SlotSafeService;
import fr.paris.lutece.plugins.appointment.service.SlotService;
import fr.paris.lutece.plugins.appointment.service.WeekDefinitionService;
import fr.paris.lutece.plugins.appointment.service.event.SlotEvent;
import fr.paris.lutece.portal.service.event.AsyncEvents;
import fr.paris.lutece.portal.service.event.EventAction;
import fr.paris.lutece.portal.service.event.Type.TypeQualifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import jakarta.enterprise.inject.spi.CDI;

public class AppointmentDeskService
{
    private static final Logger LOGGER = LogManager.getLogger( );

    /**
     * Utility class.
     */
    private AppointmentDeskService( )
    {
    }

    /**
     * Get the capacity per slot the planning of a form gives on a day: the desks beyond it were added on the desk screen.
     *
     * @param nIdForm
     *            the id of the form
     * @param day
     *            the day
     * @return the planned number of desks, 0 when no planning applies on that day
     */
    public static int getPlannedCapacity( int nIdForm, LocalDate day )
    {
        return WeekDefinitionService.findWeekDefinitionByDateOfApply( nIdForm, day, day ).stream( )
                .map( weekDefinition -> ReservationRuleService.findReservationRuleById( weekDefinition.getIdReservationRule( ) ) )
                .filter( Objects::nonNull ).mapToInt( ReservationRule::getMaxCapacityPerSlot ).max( ).orElse( 0 );
    }

    /**
     * Remove one desk from the slots of a day: each stored slot whose capacity reaches the desk loses one place, all of them or none. Nothing
     * is removed when one of these slots has no free place left (its remaining places minus the places held by booking forms), since the
     * appointments booked on it would lose their desk, nor when no slot reaches the desk. The slots are locked in the order of their ids and
     * read again under the locks, so that a booking made after the screen read them, on any instance, is seen.
     *
     * @param listSlot
     *            the slots of the day
     * @param nDesk
     *            the number of the desk, from 1
     * @return true when the desk is removed, false when appointments are booked or places held on it, or when no slot has this desk
     */
    public static boolean removeAppointmentDesk( List<Slot> listSlot, int nDesk )
    {
        List<Integer> listIdSlots = listSlot.stream( ).map( Slot::getIdSlot ).filter( nIdSlot -> nIdSlot != 0 ).distinct( ).sorted( )
                .collect( Collectors.toList( ) );
        return changeCapacity( listIdSlots, -1, -1, slot -> slot.getMaxCapacity( ) >= nDesk );
    }

    /**
     * Close one desk on each slot: the capacity of the slot, as stored, loses one place when the slot has a free place (its remaining
     * places minus the places held by booking forms); a slot without free place keeps its desk, since an appointment booked on it would
     * lose its desk. Since 2.1.0 (LUT-32856) a desk is never closed on a full slot: closing it no longer overbooks the slot. The result is
     * partial by design: each slot is changed in its own short transaction (lock of the slot, guarded update). A slot of the typical week
     * not stored yet is created first.
     * 
     * @param listSlot
     *            the slots, as the desk screen sends them
     * @return the slots whose desk is not closed, for lack of a free place
     */
    public static List<Slot> closeAppointmentDesk( List<Slot> listSlot )
    {
        List<Slot> listNotClosed = new ArrayList<>( );
        for ( Slot slot : listSlot )
        {
            if ( !changeCapacity( List.of( storedSlot( slot, -1 ) ), -1, -1, stored -> true ) )
            {
                listNotClosed.add( slot );
            }
        }
        return listNotClosed;
    }

    /**
     * Open one desk on each slot: the capacity of the slot, as stored, gains one place, up to the number of desks of the
     * day of its form. Nothing is opened on a closing day.
     *
     * @param listSlot
     *            the slots, as the desk screen sends them
     * @return the slots whose desk is not opened, already at the number of desks of the day
     */
    public static List<Slot> openAppointmentDesk( List<Slot> listSlot )
    {
        Map<String, Integer> mapDesks = new HashMap<>( );
        List<Slot> listNotOpened = new ArrayList<>( );
        for ( Slot slot : listSlot )
        {
            LocalDate day = slot.getStartingDateTime( ).toLocalDate( );
            int nDesks = mapDesks.computeIfAbsent( slot.getIdForm( ) + "/" + day, k -> getNumberOfDesks( slot.getIdForm( ), day ) );
            listNotOpened.addAll( openAppointmentDesk( List.of( slot ), nDesks ) );
        }
        return listNotOpened;
    }

    /**
     * Get the number of desks of a day of a form: the capacity per slot of the typical week applied that day, or the
     * highest capacity of the slots of the day when desks were added. Closing every desk of the day does not lower it,
     * so that a desk can be opened again.
     *
     * @param nIdForm
     *            the id of the form
     * @param day
     *            the day
     * @return the number of desks
     */
    public static int getNumberOfDesks( int nIdForm, LocalDate day )
    {
        int nDesks = SlotService.buildListSlot( nIdForm, WeekDefinitionService.findAllWeekDefinition( nIdForm ), day, day ).stream( )
                .mapToInt( Slot::getMaxCapacity ).max( ).orElse( 0 );
        WeekDefinition weekDefinition = WeekDefinitionService.findWeekDefinitionByIdFormAndClosestToDateOfApply( nIdForm, day );
        ReservationRule rule = ( weekDefinition != null ) ? ReservationRuleService.findReservationRuleById( weekDefinition.getIdReservationRule( ) ) : null;
        if ( rule != null )
        {
            nDesks = Math.max( nDesks, rule.getMaxCapacityPerSlot( ) );
        }
        return nDesks;
    }

    /**
     * Open one desk on each slot: the capacity of the slot, as stored, gains one place, up to the number of desks of the
     * day. Nothing is opened on a closing day.
     * 
     * @param listSlot
     *            the slots, as the desk screen sends them
     * @param nMaxCapacity
     *            the number of desks of the day
     * @return the slots whose desk is not opened, already at the number of desks of the day
     */
    public static List<Slot> openAppointmentDesk( List<Slot> listSlot, int nMaxCapacity )
    {
        List<Slot> listNotOpened = new ArrayList<>( );
        if ( listSlot.isEmpty( ) || ClosingDayService.findClosingDayByIdFormAndDateOfClosingDay( listSlot.get( 0 ).getIdForm( ),
                listSlot.get( 0 ).getStartingDateTime( ).toLocalDate( ) ) != null )
        {
            return listNotOpened;
        }
        for ( Slot slot : listSlot )
        {
            // one short transaction per slot: the guarded update max_capacity + 1 <= number of desks
            if ( !changeCapacity( List.of( storedSlot( slot, 1 ) ), 1, nMaxCapacity, stored -> true ) )
            {
                listNotOpened.add( slot );
            }
        }
        return listNotOpened;
    }

    /**
     * Get the id of the stored slot matching a slot sent by the desk screen, creating it when it only exists in the
     * typical week. The screen sends the capacity already moved by one place: a slot created here gets the capacity it had
     * before the change, which changeCapacity then applies once.
     * 
     * @param slot
     *            the slot sent by the screen
     * @param nDelta
     *            the places the operation adds, negative to remove
     * @return the id of the stored slot
     */
    private static int storedSlot( Slot slot, int nDelta )
    {
        if ( slot.getIdSlot( ) != 0 )
        {
            return slot.getIdSlot( );
        }
        SlotService.addDateAndTimeToSlot( slot );
        slot.setMaxCapacity( Math.max( slot.getMaxCapacity( ) - nDelta, 0 ) );
        slot.setNbRemainingPlaces( slot.getMaxCapacity( ) );
        slot.setNbPotentialRemainingPlaces( slot.getMaxCapacity( ) );
        return SlotSafeService.saveSlot( slot ).getIdSlot( );
    }

    /**
     * Add a number of places to the capacity of stored slots, all of them or none, with the protocol of the plugin: the slots locked in the
     * order of their ids, read again under the locks, then a guarded update each (SlotHome.adjustCapacity). A place is added only up to the
     * ceiling, a place is removed only when the slot has a free place. Only the capacity, the remaining places, the opening (a desk opened
     * opens the slot) and the specific flag change. The events are fired after the commit.
     * 
     * @param listIdSlot
     *            the ids of the stored slots
     * @param nDelta
     *            the places to add, negative to remove
     * @param nCeiling
     *            the highest capacity allowed when places are added
     * @param filter
     *            the slots, read under the locks, to change; the others are left as they are
     * @return true when every slot kept by the filter is changed (at least one), false when nothing is changed
     */
    private static boolean changeCapacity( List<Integer> listIdSlot, int nDelta, int nCeiling, Predicate<Slot> filter )
    {
        List<Integer> listChanged;
        try
        {
            listChanged = SlotSafeService.runUnderSlotLocks( listIdSlot, lNow -> {
                List<Integer> listIdChanged = new ArrayList<>( );
                for ( int nIdSlot : listIdSlot )
                {
                    Slot slot = SlotService.findSlotById( nIdSlot );
                    if ( slot == null || !filter.test( slot ) )
                    {
                        continue;
                    }
                    if ( !SlotHome.adjustCapacity( nIdSlot, nDelta, ( nDelta > 0 ) ? nCeiling : -1, ( nDelta < 0 ) ? -nDelta : 0, lNow ) )
                    {
                        throw new SlotFullException( "Capacity of the slot " + nIdSlot + " not changed by " + nDelta );
                    }
                    slot = SlotService.findSlotById( nIdSlot );
                    if ( nDelta > 0 )
                    {
                        slot.setIsOpen( true );
                    }
                    slot.setIsSpecific( SlotService.isSpecificSlot( slot ) );
                    SlotHome.update( slot );
                    listIdChanged.add( nIdSlot );
                }
                return listIdChanged;
            } );
        }
        catch( SlotFullException e )
        {
            // normal: the slot has all its desks already, or its places are taken; the screen tells it
            LOGGER.debug( "Desk not changed: {}", e.getMessage( ) );
            return false;
        }
        for ( int nIdSlot : listChanged )
        {
            AsyncEvents.fire( CDI.current( ).getBeanManager( ).getEvent( ).select( SlotEvent.class, new TypeQualifier( EventAction.UPDATE ) ), new SlotEvent( nIdSlot ) );
        }
        return !listChanged.isEmpty( );
    }

    /**
     * Add places to every slot of a form between two dates, for the whole day, a half day, or a time range.
     * 
     * @param incrementSlot
     *            the places to add, the dates, the times and the kind of increment
     */
    public static void incrementMaxCapacity( IncrementSlot incrementSlot )
    {

        LocalDateTime startingDateTimes;
        LocalDateTime endingDateTimes;
        boolean lace = false;

        if ( StringUtils.isNotEmpty( incrementSlot.getStartingTime( ) )
                && IncrementingType.HALFTIMEMORNING.getValue( ) != incrementSlot.getType( ).getValue( ) )
        {
            startingDateTimes = incrementSlot.getStartingDate( ).atTime( LocalTime.parse( incrementSlot.getStartingTime( ) ) );
        }
        else
        {
            startingDateTimes = incrementSlot.getStartingDate( ).atStartOfDay( );
        }

        if ( StringUtils.isNotEmpty( incrementSlot.getEndingTime( ) )
                && IncrementingType.HALFTIMEAFTERNOON.getValue( ) != incrementSlot.getType( ).getValue( ) )
        {
            endingDateTimes = incrementSlot.getEndingDate( ).atTime( LocalTime.parse( incrementSlot.getEndingTime( ) ) );
        }
        else
        {
            endingDateTimes = incrementSlot.getEndingDate( ).atTime( LocalTime.MAX );
        }

        if ( incrementSlot.getType( ).getValue( ) == IncrementingType.LACE.getValue( ) )
        {
            lace = true;
        }

        SlotSafeService.incrementMaxCapacity( incrementSlot.getIdForm( ), incrementSlot.getIncrementingValue( ), startingDateTimes, endingDateTimes, lace );
    }

}
