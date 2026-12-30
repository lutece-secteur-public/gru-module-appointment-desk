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
package fr.paris.lutece.plugins.appointment.modules.desk.web;

import java.util.Objects;
import fr.paris.lutece.portal.service.security.AccessLoggerConstants;
import fr.paris.lutece.api.user.User;
import fr.paris.lutece.plugins.appointment.business.appointment.Appointment;
import fr.paris.lutece.plugins.appointment.business.form.Form;
import fr.paris.lutece.plugins.appointment.business.planning.WeekDefinition;
import fr.paris.lutece.plugins.appointment.business.slot.Slot;
import fr.paris.lutece.plugins.appointment.modules.desk.service.AppointmentDeskService;
import fr.paris.lutece.plugins.appointment.modules.desk.util.IncrementSlot;
import fr.paris.lutece.plugins.appointment.modules.desk.util.IncrementingType;
import fr.paris.lutece.plugins.appointment.service.AppointmentResourceIdService;
import fr.paris.lutece.plugins.appointment.service.AppointmentService;
import fr.paris.lutece.plugins.appointment.service.AppointmentUtilities;
import fr.paris.lutece.plugins.appointment.service.CommentService;
import fr.paris.lutece.plugins.appointment.service.FormService;
import fr.paris.lutece.plugins.appointment.service.SlotService;
import fr.paris.lutece.plugins.appointment.service.WeekDefinitionService;
import fr.paris.lutece.plugins.appointment.web.AppointmentFormJspBean;
import fr.paris.lutece.plugins.appointment.web.dto.AppointmentFilterDTO;
import fr.paris.lutece.plugins.appointment.web.dto.AppointmentFormDTO;
import fr.paris.lutece.plugins.appointment.web.dto.CommentDTO;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import fr.paris.lutece.portal.service.admin.AccessDeniedException;
import fr.paris.lutece.portal.service.i18n.I18nService;
import fr.paris.lutece.portal.service.mailinglist.AdminMailingListService;
import fr.paris.lutece.portal.service.plugin.Plugin;
import fr.paris.lutece.portal.service.rbac.RBACService;
import fr.paris.lutece.portal.service.workgroup.AdminWorkgroupService;
import fr.paris.lutece.portal.util.mvc.admin.annotations.Controller;
import fr.paris.lutece.portal.util.mvc.commons.annotations.Action;
import fr.paris.lutece.portal.util.mvc.commons.annotations.View;
import fr.paris.lutece.portal.web.cdi.mvc.Models;
import fr.paris.lutece.util.ReferenceList;
import fr.paris.lutece.util.date.DateUtil;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.ZoneId;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.stream.Collectors;
import java.util.Map;
import java.util.function.Consumer;

import jakarta.enterprise.context.SessionScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.apache.commons.text.StringEscapeUtils;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

/**
 * This class provides the user interface to manage AppointmentDesk features ( manage, create, modify, remove )
 */
@SessionScoped
@Named
@Controller( controllerJsp = "ManageAppointmentDesks.jsp", controllerPath = "jsp/admin/plugins/appointment/modules/desk/", right = AppointmentFormJspBean.RIGHT_MANAGEAPPOINTMENTFORM, securityTokenEnabled = true )
public class AppointmentDeskJspBean extends AbstractManageAppointmentDeskJspBean
{
    private static final Logger LOGGER = LogManager.getLogger( );
    /**
     *
     */
    private static final long serialVersionUID = -2761497602249048780L;

    @Inject
    private Models _models;

    // Templates
    private static final String TEMPLATE_MANAGE_APPOINTMENTDESKS = "/admin/plugins/appointment/modules/desk/manage_appointmentdesks.html";

    // Parameters
    private static final String PARAMETER_ID_FORM = "id_form";
    private static final String PARAMETER_CONTEXT = "context";
    private static final String PARAMETER_NUMB_DESK = "numb_desk";
    private static final String PARAMETER_DATE_DAY = "day";
    private static final String PARAMETER_DATA = "data";
    private static final String PARAMETER_DESK = "desk";

    private static final String PARAMETER_ENDING_DATE = "ending_date";
    private static final String PARAMETER_STARTING_DATE = "starting_date";
    private static final String PARAMETER_STARTING_TIME = "starting_time";
    private static final String PARAMETER_ENDING_TIME = "ending_time";
    private static final String PARAMETER_INCREMENTING_VALUE = "incrementing_value";
    private static final String PARAMETER_TYPE = "type";
    // Properties for page titles
    private static final String PROPERTY_PAGE_TITLE_MANAGE_APPOINTMENTDESKS = "module.appointment.desk.manage_appointmentdesks.pageTitle";

    // Markers
    private static final String MARK_LOCALE = "language";
    private static final String MARK_MACRO_LOCALE = "locale";
    private static final String MARK_DATE_DAY = "day";
    private static final String MARK_ID_FORM = "idForm";
    private static final String MARK_LIST_COMMENTS = "list_comments";
    private static final String MARK_LIST_SLOT = "list_slot";
    private static final String MARK_LIST_APPOINTMENT = "list_appointment";
    private static final String MARK_RIGHT_VIEW = "rightView";
    private static final String MESSAGE_BUSY = "module.appointment.desk.label.busy";
    private static final String MARK_LIST_TYPE = "list_types";
    private static final String MARK_FORM = "appointmentForm";
    private static final String MARK_ACTIVATE_EDIT_MODE = "activateEditMode";
    private static final String MARK_MAILING_LIST = "mailing_list";
    private static final String MARK_CONTEXT = "context";
    private static final String MARK_APPOINTMENT_DESK_ENABLED = "isDeskInstalled";
    private static final String MARK_PLANNED_CAPACITY = "plannedCapacity";

    // Properties

    // Validations

    // Views
    private static final String VIEW_MANAGE_APPOINTMENTDESKS = "manageAppointmentDesks";

    // Actions
    private static final String ACTION_CLOSE_APPOINTMENTDESK = "closeAppointmentDesk";
    private static final String ACTION_OPEN_APPOINTMENTDESK = "openAppointmentDesk";
    private static final String ACTION_INCREMENT_MAX_CAPACITY = "incrementMaxCapacity";
    private static final String ACTION_REMOVE_APPOINTMENTDESK = "removeAppointmentDesk";

    // Infos

    private static final String PROPERTY_MESSAGE_ERROR_PARSING_JSON = "module.appointment.desk.error.parsing.json";
    private static final String PROPERTY_MESSAGE_ERROR_ACCESS_DENIED = "module.appointment.desk.error.access.denied";
    private static final String PROPERTY_MESSAGE_ERROR_INCREMENT_INVALID = "module.appointment.desk.error.increment.invalid";
    private static final String PROPERTY_MESSAGE_ERROR_REMOVE_DESK_INVALID = "module.appointment.desk.error.removeDesk.invalid";
    private static final String PROPERTY_MESSAGE_ERROR_REMOVE_DESK_BOOKED = "module.appointment.desk.error.removeDesk.booked";
    private static final String PROPERTY_MESSAGE_WARNING_CLOSE_DESK_BOOKED = "module.appointment.desk.warning.closeDesk.booked";
    private static final String PROPERTY_MESSAGE_WARNING_OPEN_DESK_CEILING = "module.appointment.desk.warning.openDesk.ceiling";
    private static final DateTimeFormatter FORMATTER_SLOT = DateTimeFormatter.ofPattern( "dd/MM/yyyy HH:mm" );
    private static final DateTimeFormatter FORMATTER_TIME = DateTimeFormatter.ofPattern( "HH:mm" );
    private static final ObjectMapper MAPPER = new ObjectMapper( ).registerModule( new JavaTimeModule( ) )
            .configure( DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false );
    private String _strContext;

    /**
     * Build the Manage View
     * 
     * @param request
     *            The HTTP request
     * @return The page
     * @throws AccessDeniedException
     *             If the user cannot see the form
     */
    @View( value = VIEW_MANAGE_APPOINTMENTDESKS, defaultView = true, securityTokenAction = ACTION_INCREMENT_MAX_CAPACITY )
    public String getManageAppointmentDesks( HttpServletRequest request ) throws AccessDeniedException
    {
        Plugin moduleAppointmentDesk = getPlugin( );
        String strIdForm = request.getParameter( PARAMETER_ID_FORM );
        int nIdForm = NumberUtils.toInt( strIdForm, -1 );
        Form form = FormService.findFormLightByPrimaryKey( nIdForm );
        if ( form == null )
        {
            return redirect( request, AppointmentFormJspBean.getURLManageAppointmentForms( request ) );
        }
        User user = getUser( );
        // The day shows the desks and the slots of the form: the same access as its calendar
        if ( !RBACService.isAuthorized( AppointmentFormDTO.RESOURCE_TYPE, strIdForm, AppointmentResourceIdService.PERMISSION_VIEW_FORM, user )
                || !AdminWorkgroupService.isAuthorized( form, user ) )
        {
            throw new AccessDeniedException( AppointmentResourceIdService.PERMISSION_VIEW_FORM );
        }
        String strDayDate = request.getParameter( PARAMETER_DATE_DAY );
        String strContext = request.getParameter( PARAMETER_CONTEXT );
        _strContext = StringUtils.isNotEmpty( strContext ) ? strContext : StringUtils.defaultString( _strContext );
        boolean activateEditMode = true;
        LocalDate dateDay = null;
        if ( !RBACService.isAuthorized( AppointmentFormDTO.RESOURCE_TYPE, strIdForm, AppointmentResourceIdService.PERMISSION_MODIFY_ADVANCED_SETTING_FORM,
                user ) )
        {
            activateEditMode = false;
        }
        HashMap<LocalDate, WeekDefinition> mapWeekDefinition = WeekDefinitionService.findAllWeekDefinition( nIdForm );
        if ( StringUtils.isNotEmpty( strDayDate ) )
        {
            Date dateofDay = DateUtil.formatDate( strDayDate, getLocale( ) );
            if ( dateofDay != null )
            {
                dateDay = dateofDay.toInstant( ).atZone( ZoneId.systemDefault( ) ).toLocalDate( );
            }
            else
            {
                try
                {
                    dateDay = LocalDate.parse( strDayDate );
                }
                catch( Exception e )
                {
                    dateDay = LocalDate.now( );
                }
                strDayDate = DateUtil.getDateString( Date.from( dateDay.atStartOfDay( ).atZone( ZoneId.systemDefault( ) ).toInstant( ) ), getLocale( ) );
            }
        }
        else
        {
            dateDay = LocalDate.now( );
            strDayDate = DateUtil.getDateString( Date.from( dateDay.atStartOfDay( ).atZone( ZoneId.systemDefault( ) ).toInstant( ) ), getLocale( ) );
        }
        List<Slot> listSlot = SlotService.buildListSlot( nIdForm, mapWeekDefinition, dateDay, dateDay );
        int appointmentDesk = AppointmentDeskService.getNumberOfDesks( nIdForm, dateDay );
        java.sql.Date dateSqlDaey = java.sql.Date.valueOf( dateDay );
        List<CommentDTO> listComment = CommentService.buildCommentDTO( CommentService.findListCommentsInclusive( dateSqlDaey, dateSqlDaey, nIdForm ) );

        AppointmentFilterDTO filter = new AppointmentFilterDTO( );
        filter.setIdForm( nIdForm );
        filter.setStartingDateOfSearch( java.sql.Date.valueOf( dateDay ) );
        filter.setEndingDateOfSearch( java.sql.Date.valueOf( dateDay ) );
        filter.setStatus( 0 );
        List<Appointment> listAppt = AppointmentService.findListAppointmentsByFilter( filter );

        _models.put( MARK_ACTIVATE_EDIT_MODE, activateEditMode );
        _models.put( MARK_CONTEXT, _strContext );
        _models.put( MARK_LIST_COMMENTS, listComment );
        _models.put( PARAMETER_NUMB_DESK, appointmentDesk );
        _models.put( MARK_LIST_SLOT, listSlot );
        boolean bRightView = RBACService.isAuthorized( AppointmentFormDTO.RESOURCE_TYPE, strIdForm, AppointmentResourceIdService.PERMISSION_VIEW_APPOINTMENT,
                user );
        _models.put( MARK_RIGHT_VIEW, bRightView );
        _models.put( MARK_LIST_APPOINTMENT, bRightView ? listAppt : getBusyPlaces( listAppt ) );
        _models.put( MARK_LOCALE, getLocale( ) );
        _models.put( MARK_DATE_DAY, strDayDate );
        _models.put( MARK_ID_FORM, nIdForm );
        _models.put( MARK_FORM, form );
        _models.put( MARK_MACRO_LOCALE, getLocale( ) );
        _models.put( MARK_LIST_TYPE, getListTypes( ) );
        _models.put( MARK_MAILING_LIST, AdminMailingListService.getMailingLists( getUser( ) ) );
        _models.put( AppointmentUtilities.MARK_PERMISSION_ADD_COMMENT, String.valueOf(
                RBACService.isAuthorized( AppointmentFormDTO.RESOURCE_TYPE, strIdForm, AppointmentResourceIdService.PERMISSION_ADD_COMMENT_FORM, user ) ) );
        _models.put( AppointmentUtilities.MARK_PERMISSION_MODERATE_COMMENT, String.valueOf( RBACService.isAuthorized( AppointmentFormDTO.RESOURCE_TYPE, strIdForm,
                AppointmentResourceIdService.PERMISSION_MODERATE_COMMENT_FORM, user ) ) );
        _models.put( AppointmentUtilities.MARK_PERMISSION_ACCESS_CODE, user.getAccessCode( ) );
        _models.put( MARK_APPOINTMENT_DESK_ENABLED, ( moduleAppointmentDesk != null ) && moduleAppointmentDesk.isInstalled( ) );
        _models.put( MARK_PLANNED_CAPACITY, AppointmentDeskService.getPlannedCapacity( nIdForm, dateDay ) );

        return getPage( PROPERTY_PAGE_TITLE_MANAGE_APPOINTMENTDESKS, TEMPLATE_MANAGE_APPOINTMENTDESKS );
    }

    /**
     * Get the places taken by the appointments, with a common label: what the page needs to show which desks are busy
     *
     * @param listAppointment
     *            the appointments of the day
     * @return new appointments with the id, the slots, the number of places and the date used to sort them only
     */
    private List<Appointment> getBusyPlaces( List<Appointment> listAppointment )
    {
        fr.paris.lutece.plugins.appointment.business.user.User userBusy = new fr.paris.lutece.plugins.appointment.business.user.User( );
        userBusy.setLastName( I18nService.getLocalizedString( MESSAGE_BUSY, getLocale( ) ) );
        return listAppointment.stream( ).map( appointment -> {
            Appointment busyPlaces = new Appointment( );
            busyPlaces.setIdAppointment( appointment.getIdAppointment( ) );
            busyPlaces.setSlot( appointment.getSlot( ) );
            busyPlaces.setNbPlaces( appointment.getNbPlaces( ) );
            busyPlaces.setDateAppointmentTaken( appointment.getDateAppointmentTaken( ) );
            busyPlaces.setUser( userBusy );
            return busyPlaces;
        } ).collect( Collectors.toList( ) );
    }

    /**
     * Close one desk on the slots the desk screen selected. A slot without free place keeps its desk: the screen lists them, so that the
     * agent knows which appointments are left to handle.
     *
     * @param request
     *            The Http request, whose data parameter carries the slots as JSON
     * @return The url of the desk screen, which shows the error if any
     */
    @Action( value = ACTION_CLOSE_APPOINTMENTDESK, securityTokenAction = ACTION_INCREMENT_MAX_CAPACITY )
    public String docloseAppointmentDesk( HttpServletRequest request )
    {
        return processSlots( request, listSlots -> {
            List<Slot> listNotClosed = AppointmentDeskService.closeAppointmentDesk( listSlots );
            logDesks( "appointment.closeDesk", listSlots, listNotClosed );
            warnSlots( PROPERTY_MESSAGE_WARNING_CLOSE_DESK_BOOKED, listNotClosed );
        } );
    }

    /**
     * Open one desk on the slots the desk screen selected. A slot already at the number of desks of the day is not opened: the screen lists
     * them.
     *
     * @param request
     *            The Http request, whose data parameter carries the slots as JSON
     * @return The url of the desk screen, which shows the error if any
     */
    @Action( value = ACTION_OPEN_APPOINTMENTDESK, securityTokenAction = ACTION_INCREMENT_MAX_CAPACITY )
    public String doOpenAppointmentDesk( HttpServletRequest request )
    {
        return processSlots( request, listSlots -> {
            List<Slot> listNotOpened = AppointmentDeskService.openAppointmentDesk( listSlots );
            logDesks( "appointment.openDesk", listSlots, listNotOpened );
            warnSlots( PROPERTY_MESSAGE_WARNING_OPEN_DESK_CEILING, listNotOpened );
        } );
    }

    /**
     * Remove a desk added beyond the planning of the form, on the day the desk screen shows. The desks of the planning cannot be removed here,
     * nor a desk with appointments booked on it.
     *
     * @param request
     *            The Http request, with the form, the day (yyyy-MM-dd) and the number of the desk
     * @return The url of the desk screen, which shows the error if any
     */
    @Action( value = ACTION_REMOVE_APPOINTMENTDESK, securityTokenAction = ACTION_INCREMENT_MAX_CAPACITY )
    public String doRemoveAppointmentDesk( HttpServletRequest request )
    {
        String strIdForm = request.getParameter( PARAMETER_ID_FORM );
        int nIdForm = NumberUtils.toInt( strIdForm, -1 );
        int nDesk = NumberUtils.toInt( request.getParameter( PARAMETER_DESK ), 0 );
        Form form = FormService.findFormLightByPrimaryKey( nIdForm );
        User user = getUser( );
        if ( form == null || !RBACService.isAuthorized( AppointmentFormDTO.RESOURCE_TYPE, strIdForm,
                AppointmentResourceIdService.PERMISSION_MODIFY_ADVANCED_SETTING_FORM, user ) || !AdminWorkgroupService.isAuthorized( form, user ) )
        {
            addError( PROPERTY_MESSAGE_ERROR_ACCESS_DENIED, getLocale( ) );
            return redirectToManageAppointmentDesks( request );
        }
        LocalDate day = parseIsoDate( request.getParameter( PARAMETER_DATE_DAY ) );
        if ( day == null || nDesk <= AppointmentDeskService.getPlannedCapacity( nIdForm, day ) )
        {
            addError( PROPERTY_MESSAGE_ERROR_REMOVE_DESK_INVALID, getLocale( ) );
        }
        else if ( !AppointmentDeskService.removeAppointmentDesk(
                SlotService.buildListSlot( nIdForm, WeekDefinitionService.findAllWeekDefinition( nIdForm ), day, day ), nDesk ) )
        {
            addError( PROPERTY_MESSAGE_ERROR_REMOVE_DESK_BOOKED, getLocale( ) );
        }
        else
        {
            logAdminAction( AccessLoggerConstants.EVENT_TYPE_DELETE, "appointment.removeDesk", Map.of( "id_form", nIdForm, "day", day.toString( ), "desk", nDesk ) );
        }
        return redirectToManageAppointmentDesks( request );
    }

    /**
     * Parse a date written yyyy-MM-dd.
     *
     * @param strDate
     *            The date
     * @return The date, or null when it is missing or not valid
     */
    private static LocalDate parseIsoDate( String strDate )
    {
        if ( StringUtils.isEmpty( strDate ) )
        {
            return null;
        }
        try
        {
            return LocalDate.parse( strDate );
        }
        catch( DateTimeParseException e )
        {
            return null;
        }
    }

    /**
     * Read the slots sent by the desk screen and apply an operation to them, once the user is proven to hold the right
     * on the form of every slot: the form of a stored slot is the stored one, never the one the screen sent.
     *
     * @param request
     *            The Http request, whose data parameter carries the slots as JSON
     * @param operation
     *            The operation on the slots
     * @return The url of the desk screen, on the day the request came from, which shows the error if any
     */
    private String processSlots( HttpServletRequest request, Consumer<List<Slot>> operation )
    {
        List<Slot> listSlots;
        try
        {
            listSlots = MAPPER.readValue( unescape( request.getParameter( PARAMETER_DATA ) ), new TypeReference<List<Slot>>( )
            {
            } );
        }
        catch( JsonProcessingException | IllegalArgumentException e )
        {
            // The data comes from the browser and the user gets a message: this is not an error of the application
            LOGGER.info( "The slots sent by the desk screen cannot be read: {}", e.getClass( ).getSimpleName( ) );
            listSlots = null;
        }
        if ( listSlots == null || listSlots.isEmpty( ) )
        {
            addError( PROPERTY_MESSAGE_ERROR_PARSING_JSON, getLocale( ) );
            return redirectToManageAppointmentDesks( request );
        }
        for ( Slot slot : listSlots )
        {
            Slot stored = ( slot.getIdSlot( ) != 0 ) ? SlotService.findSlotById( slot.getIdSlot( ) ) : null;
            int nIdForm = ( stored != null ) ? stored.getIdForm( ) : slot.getIdForm( );
            if ( ( slot.getIdSlot( ) != 0 && stored == null ) || !RBACService.isAuthorized( AppointmentFormDTO.RESOURCE_TYPE, Integer.toString( nIdForm ),
                    AppointmentResourceIdService.PERMISSION_MODIFY_ADVANCED_SETTING_FORM, (User) getUser( ) ) || !isInWorkgroupOfUser( nIdForm ) )
            {
                addError( PROPERTY_MESSAGE_ERROR_ACCESS_DENIED, getLocale( ) );
                return redirectToManageAppointmentDesks( request );
            }
            slot.setIdForm( nIdForm );
        }
        operation.accept( listSlots );
        return redirectToManageAppointmentDesks( request );
    }

    /**
     * Writes in the access log the opening or the closing of desks: the forms, the number of slots selected and the number changed
     *
     * @param strEventCode
     *            the code of the event
     * @param listSlot
     *            the slots selected
     * @param listUnchanged
     *            the slots left unchanged
     */
    private void logDesks( String strEventCode, List<Slot> listSlot, List<Slot> listUnchanged )
    {
        String strForms = listSlot.stream( ).map( Slot::getIdForm ).distinct( ).sorted( ).map( String::valueOf ).collect( Collectors.joining( "," ) );
        String strDays = listSlot.stream( ).map( Slot::getStartingDateTime ).filter( Objects::nonNull ).map( start -> start.toLocalDate( ).toString( ) ).distinct( ).sorted( )
                .collect( Collectors.joining( "," ) );
        logAdminBulkAction( AccessLoggerConstants.EVENT_TYPE_MODIFY, strEventCode, listSlot.size( ), listSlot.size( ) - listUnchanged.size( ), true,
                Map.of( "id_form", strForms, "days", strDays ) );
    }

    /**
     * Warn the agent of the slots an operation of the desk screen left unchanged, with their date and time
     *
     * @param strMessageKey
     *            the key of the message, whose argument is the list of the slots
     * @param listSlot
     *            the slots left unchanged
     */
    private void warnSlots( String strMessageKey, List<Slot> listSlot )
    {
        if ( !listSlot.isEmpty( ) )
        {
            String strSlots = listSlot.stream( ).map( slot -> FORMATTER_SLOT.format( slot.getStartingDateTime( ) )
                    + ( ( slot.getEndingDateTime( ) != null ) ? "-" + FORMATTER_TIME.format( slot.getEndingDateTime( ) ) : "" ) ).collect( Collectors.joining( ", " ) );
            addWarning( I18nService.getLocalizedString( strMessageKey, new Object [ ] {
                    strSlots
            }, getLocale( ) ) );
        }
    }

    /**
     * Tells whether a form belongs to a workgroup of the current user: the same check as the day view.
     *
     * @param nIdForm
     *            the id of the form
     * @return true if the form exists and the user may see it
     */
    private boolean isInWorkgroupOfUser( int nIdForm )
    {
        Form form = FormService.findFormLightByPrimaryKey( nIdForm );
        return form != null && AdminWorkgroupService.isAuthorized( form, getUser( ) );
    }

    /**
     * Redirect to the desk screen of the form, on the day and in the context the request came from
     *
     * @param request
     *            The Http request
     * @return The url of the desk screen
     */
    private String redirectToManageAppointmentDesks( HttpServletRequest request )
    {
        Map<String, String> mapParameters = new HashMap<>( );
        mapParameters.put( PARAMETER_ID_FORM, StringUtils.defaultString( request.getParameter( PARAMETER_ID_FORM ) ) );
        mapParameters.put( PARAMETER_DATE_DAY, StringUtils.defaultString( request.getParameter( PARAMETER_DATE_DAY ) ) );
        mapParameters.put( PARAMETER_CONTEXT, StringUtils.defaultString( request.getParameter( PARAMETER_CONTEXT ) ) );
        return redirect( request, VIEW_MANAGE_APPOINTMENTDESKS, mapParameters );
    }

    /**
     * Undo the HTML escaping the request filter applies to a JSON parameter.
     *
     * @param strJson
     *            The parameter
     * @return The JSON, or null
     */
    private static String unescape( String strJson )
    {
        if ( strJson == null )
        {
            return null;
        }
        String strPrevious;
        String strCurrent = strJson;
        do
        {
            strPrevious = strCurrent;
            strCurrent = StringEscapeUtils.unescapeHtml4( strCurrent );
        }
        while ( !strCurrent.equals( strPrevious ) );
        return strCurrent;
    }

    /**
     * Add places to the slots of a form between two dates, then show the desk screen again.
     *
     * @param request
     *            The Http request
     * @return The HTML of the desk screen
     * @throws AccessDeniedException
     *             If the user may not modify the form
     */
    @Action( ACTION_INCREMENT_MAX_CAPACITY )
    public String doIncrementMaxCapacity( HttpServletRequest request ) throws AccessDeniedException
    {
        IncrementSlot incrementSlot = new IncrementSlot( );
        String strIdForm = request.getParameter( PARAMETER_ID_FORM );
        if ( !RBACService.isAuthorized( AppointmentFormDTO.RESOURCE_TYPE, strIdForm, AppointmentResourceIdService.PERMISSION_MODIFY_ADVANCED_SETTING_FORM,
                (User) getUser( ) ) || !isInWorkgroupOfUser( NumberUtils.toInt( strIdForm, -1 ) ) )
        {
            throw new AccessDeniedException( AppointmentResourceIdService.PERMISSION_MODIFY_ADVANCED_SETTING_FORM );
        }
        if ( populate( request, incrementSlot ) )
        {
            AppointmentDeskService.incrementMaxCapacity( incrementSlot );
            logAdminAction( AccessLoggerConstants.EVENT_TYPE_MODIFY, "appointment.incrementMaxCapacity", Map.of( "id_form", incrementSlot.getIdForm( ), "places",
                    incrementSlot.getIncrementingValue( ), "from", String.valueOf( incrementSlot.getStartingDate( ) ), "to",
                    String.valueOf( incrementSlot.getEndingDate( ) ) ) );
        }
        else
        {
            addError( PROPERTY_MESSAGE_ERROR_INCREMENT_INVALID, getLocale( ) );
        }

        return getManageAppointmentDesks( request );
    }

    /**
     * List of all the available type
     * 
     * @return the list of the type
     */
    private ReferenceList getListTypes( )
    {
        ReferenceList refListType = new ReferenceList( );
        refListType.addItem( IncrementingType.FULLTIME.getValue( ), I18nService.getLocalizedString( IncrementingType.FULLTIME.getKey( ), getLocale( ) ) );
        refListType.addItem( IncrementingType.HALFTIMEMORNING.getValue( ),
                I18nService.getLocalizedString( IncrementingType.HALFTIMEMORNING.getKey( ), getLocale( ) ) );
        refListType.addItem( IncrementingType.HALFTIMEAFTERNOON.getValue( ),
                I18nService.getLocalizedString( IncrementingType.HALFTIMEAFTERNOON.getKey( ), getLocale( ) ) );
        refListType.addItem( IncrementingType.LACE.getValue( ), I18nService.getLocalizedString( IncrementingType.LACE.getKey( ), getLocale( ) ) );

        return refListType;
    }

    /**
     * Fill the increment from the request.
     *
     * @param request
     *            The Http request
     * @param incrementSlot
     *            The increment to fill
     * @return true when every value of the request is valid: numbers, dates of the locale, a known type
     */
    private boolean populate( HttpServletRequest request, IncrementSlot incrementSlot )
    {
        Date startingDate = DateUtil.formatDate( request.getParameter( PARAMETER_STARTING_DATE ), getLocale( ) );
        Date endingDate = DateUtil.formatDate( request.getParameter( PARAMETER_ENDING_DATE ), getLocale( ) );
        int nIdForm = NumberUtils.toInt( request.getParameter( PARAMETER_ID_FORM ), -1 );
        int nValue = NumberUtils.toInt( request.getParameter( PARAMETER_INCREMENTING_VALUE ), 0 );
        IncrementingType type = IncrementingType.valueOf( NumberUtils.toInt( request.getParameter( PARAMETER_TYPE ), -1 ) );

        if ( startingDate == null || endingDate == null || nIdForm < 0 || nValue == 0 || type == null )
        {
            return false;
        }
        incrementSlot.setIdForm( nIdForm );
        incrementSlot.setEndingTime( request.getParameter( PARAMETER_ENDING_TIME ) );
        incrementSlot.setStartingTime( request.getParameter( PARAMETER_STARTING_TIME ) );
        incrementSlot.setIncrementingValue( nValue );
        incrementSlot.setStartingDate( startingDate.toInstant( ).atZone( ZoneId.systemDefault( ) ).toLocalDate( ) );
        incrementSlot.setEndingDate( endingDate.toInstant( ).atZone( ZoneId.systemDefault( ) ).toLocalDate( ) );
        incrementSlot.setType( type );
        return true;
    }
}
