package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.CreateSupportTicketRequest;
import com.bookfarmvilla.dto.response.AdminSupportTicketResponse;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.dto.response.SupportTicketResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.SupportTicket;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.SupportTicketMode;
import com.bookfarmvilla.entity.enums.SupportTicketStatus;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.SupportTicketRepository;
import com.bookfarmvilla.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SupportTicketServiceTest {

    private static final String USER_ID = "user-1";
    private static final String OTHER_USER_ID = "user-2";
    private static final String ADMIN_ID = "admin-1";
    private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");

    @Mock
    private SupportTicketRepository ticketRepository;

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private Clock clock;

    @Mock
    private PushNotificationService pushNotificationService;

    @InjectMocks
    private SupportTicketService service;

    @Test
    void cancellationWithoutBookingIsRejected() {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user(USER_ID, "Customer")));

        assertThrows(BadRequestException.class, () -> service.createTicket(USER_ID,
                new CreateSupportTicketRequest(
                        SupportTicketMode.CUSTOMER, "CANCELLATION", "Please cancel", null)));
        verify(ticketRepository, never()).save(any());
    }

    @Test
    void cancellationWithOtherCustomersBookingIsRejected() {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user(USER_ID, "Customer")));
        // The scoped lookup finds nothing: the booking is not this customer's.
        when(bookingRepository.findByIdAndCustomerUserId("booking-1", USER_ID))
                .thenReturn(Optional.empty());

        assertThrows(BadRequestException.class, () -> service.createTicket(USER_ID,
                new CreateSupportTicketRequest(
                        SupportTicketMode.CUSTOMER, "CANCELLATION", "Please cancel", "booking-1")));
        verify(ticketRepository, never()).save(any());
    }

    @Test
    void cancellationWithOwnNonConfirmedBookingIsRejected() {
        User customer = user(USER_ID, "Customer");
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(customer));
        when(bookingRepository.findByIdAndCustomerUserId("booking-1", USER_ID))
                .thenReturn(Optional.of(booking("booking-1", customer, BookingStatus.PENDING)));

        assertThrows(BadRequestException.class, () -> service.createTicket(USER_ID,
                new CreateSupportTicketRequest(
                        SupportTicketMode.CUSTOMER, "CANCELLATION", "Please cancel", "booking-1")));
        verify(ticketRepository, never()).save(any());
    }

    @Test
    void cancellationInPartnerModeIsRejected() {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user(USER_ID, "Partner")));

        assertThrows(BadRequestException.class, () -> service.createTicket(USER_ID,
                new CreateSupportTicketRequest(
                        SupportTicketMode.PARTNER, "CANCELLATION", "Cancel this", "booking-1")));
        verify(ticketRepository, never()).save(any());
    }

    @Test
    void cancellationWithOwnConfirmedBookingIsAccepted() {
        User customer = user(USER_ID, "Customer");
        Booking booking = booking("booking-1", customer, BookingStatus.CONFIRMED);
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(customer));
        when(bookingRepository.findByIdAndCustomerUserId("booking-1", USER_ID))
                .thenReturn(Optional.of(booking));
        when(ticketRepository.save(any(SupportTicket.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        SupportTicketResponse response = service.createTicket(USER_ID,
                new CreateSupportTicketRequest(
                        SupportTicketMode.CUSTOMER, "CANCELLATION", "Please cancel", "booking-1"));

        assertEquals(SupportTicketMode.CUSTOMER, response.mode());
        assertEquals("booking-1", response.bookingId());
        assertEquals(SupportTicketStatus.RECEIVED, response.status());
        // The booking itself is not cancelled by raising the ticket.
        assertEquals(BookingStatus.CONFIRMED, booking.getStatus());
    }

    @Test
    void customerAndPartnerListsStaySeparateForSameUser() {
        Pageable pageable = PageRequest.of(0, 20);
        SupportTicket customerTicket = ticket("ticket-c", SupportTicketMode.CUSTOMER);
        SupportTicket partnerTicket = ticket("ticket-p", SupportTicketMode.PARTNER);
        when(ticketRepository.findByUser_IdAndModeOrderByCreatedAtDesc(
                USER_ID, SupportTicketMode.CUSTOMER, pageable))
                .thenReturn(new PageImpl<>(List.of(customerTicket), pageable, 1));
        when(ticketRepository.findByUser_IdAndModeOrderByCreatedAtDesc(
                USER_ID, SupportTicketMode.PARTNER, pageable))
                .thenReturn(new PageImpl<>(List.of(partnerTicket), pageable, 1));

        PageResponse<SupportTicketResponse> customerList =
                service.listOwnTickets(USER_ID, SupportTicketMode.CUSTOMER, pageable);
        PageResponse<SupportTicketResponse> partnerList =
                service.listOwnTickets(USER_ID, SupportTicketMode.PARTNER, pageable);

        assertEquals(1, customerList.totalElements());
        assertEquals("ticket-c", customerList.content().get(0).id());
        assertEquals(SupportTicketMode.CUSTOMER, customerList.content().get(0).mode());
        assertEquals(1, partnerList.totalElements());
        assertEquals("ticket-p", partnerList.content().get(0).id());
        assertEquals(SupportTicketMode.PARTNER, partnerList.content().get(0).mode());
        verify(ticketRepository).findByUser_IdAndModeOrderByCreatedAtDesc(
                eq(USER_ID), eq(SupportTicketMode.CUSTOMER), any());
        verify(ticketRepository).findByUser_IdAndModeOrderByCreatedAtDesc(
                eq(USER_ID), eq(SupportTicketMode.PARTNER), any());
    }

    @Test
    void reopenResolvedTicketReturnsToReceivedAndClearsResolver() {
        SupportTicket ticket = ticket("ticket-1", SupportTicketMode.CUSTOMER);
        ticket.setStatus(SupportTicketStatus.RESOLVED);
        ticket.setResolvedAt(NOW);
        ticket.setResolvedByUser(user(ADMIN_ID, "Admin"));
        ticket.setResolvedByName("Admin");
        when(ticketRepository.findByIdAndUser_Id("ticket-1", USER_ID))
                .thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any(SupportTicket.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        SupportTicketResponse response = service.reopenTicket(USER_ID, "ticket-1");

        assertEquals(SupportTicketStatus.RECEIVED, response.status());
        assertNull(response.resolvedAt());
        assertNull(response.resolvedByAdminId());
        assertNull(response.resolvedByAdminName());
    }

    @Test
    void reopenOpenTicketIsRejected() {
        SupportTicket ticket = ticket("ticket-1", SupportTicketMode.CUSTOMER);
        when(ticketRepository.findByIdAndUser_Id("ticket-1", USER_ID))
                .thenReturn(Optional.of(ticket));

        assertThrows(BadRequestException.class, () -> service.reopenTicket(USER_ID, "ticket-1"));
        verify(ticketRepository, never()).save(any());
    }

    @Test
    void reopenOtherUsersTicketIsNotFound() {
        when(ticketRepository.findByIdAndUser_Id("ticket-1", OTHER_USER_ID))
                .thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> service.reopenTicket(OTHER_USER_ID, "ticket-1"));
    }

    @Test
    void adminResolveRecordsAdminIdNameAndTime() {
        SupportTicket ticket = ticket("ticket-1", SupportTicketMode.PARTNER);
        ticket.setStatus(SupportTicketStatus.IN_PROGRESS);
        when(ticketRepository.findById("ticket-1")).thenReturn(Optional.of(ticket));
        when(userRepository.findById(ADMIN_ID)).thenReturn(Optional.of(user(ADMIN_ID, "Team Admin")));
        when(clock.instant()).thenReturn(NOW);
        when(ticketRepository.save(any(SupportTicket.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        AdminSupportTicketResponse response = service.markResolved("ticket-1", ADMIN_ID);

        assertEquals(SupportTicketStatus.RESOLVED, response.status());
        assertEquals(NOW, response.resolvedAt());
        assertEquals(ADMIN_ID, response.resolvedByAdminId());
        assertEquals("Team Admin", response.resolvedByAdminName());
        assertEquals(USER_ID, response.userId());
    }

    @Test
    void adminInProgressOnResolvedTicketIsRejected() {
        SupportTicket ticket = ticket("ticket-1", SupportTicketMode.CUSTOMER);
        ticket.setStatus(SupportTicketStatus.RESOLVED);
        ticket.setResolvedAt(NOW);
        when(ticketRepository.findById("ticket-1")).thenReturn(Optional.of(ticket));

        assertThrows(BadRequestException.class, () -> service.markInProgress("ticket-1"));
        verify(ticketRepository, never()).save(any());
    }

    @Test
    void cleanupDeletesOnlyTicketsResolvedMoreThan72HoursAgo() {
        when(clock.instant()).thenReturn(NOW);
        when(ticketRepository.deleteResolvedBefore(any(Instant.class))).thenReturn(3);

        int deleted = service.cleanupResolvedTickets();

        assertEquals(3, deleted);
        ArgumentCaptor<Instant> cutoff = ArgumentCaptor.forClass(Instant.class);
        verify(ticketRepository).deleteResolvedBefore(cutoff.capture());
        assertEquals(NOW.minus(Duration.ofHours(72)), cutoff.getValue());
    }

    @Test
    void listingModeTicketIsCreatedAndListedSeparately() {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user(USER_ID, "Lister")));
        when(ticketRepository.save(any(SupportTicket.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        SupportTicketResponse created = service.createTicket(USER_ID,
                new CreateSupportTicketRequest(
                        SupportTicketMode.LISTING, "OTHER", "Need help with my listing", null));
        assertEquals(SupportTicketMode.LISTING, created.mode());

        Pageable pageable = PageRequest.of(0, 20);
        SupportTicket listingTicket = ticket("ticket-l", SupportTicketMode.LISTING);
        when(ticketRepository.findByUser_IdAndModeOrderByCreatedAtDesc(
                USER_ID, SupportTicketMode.LISTING, pageable))
                .thenReturn(new PageImpl<>(List.of(listingTicket), pageable, 1));

        PageResponse<SupportTicketResponse> listingList =
                service.listOwnTickets(USER_ID, SupportTicketMode.LISTING, pageable);
        assertEquals(1, listingList.totalElements());
        assertEquals(SupportTicketMode.LISTING, listingList.content().get(0).mode());
    }

    private User user(String id, String name) {
        User user = new User();
        user.setId(id);
        user.setName(name);
        user.setPhone("9999999999");
        return user;
    }

    private Booking booking(String id, User customer, BookingStatus status) {
        Booking booking = new Booking();
        booking.setId(id);
        booking.setBookingNumber("BFV-1");
        booking.setCustomerUser(customer);
        booking.setStatus(status);
        return booking;
    }

    private SupportTicket ticket(String id, SupportTicketMode mode) {
        SupportTicket ticket = new SupportTicket();
        ticket.setId(id);
        ticket.setUser(user(USER_ID, "Customer"));
        ticket.setMode(mode);
        ticket.setTopic("OTHER");
        ticket.setMessage("Need help");
        ticket.setStatus(SupportTicketStatus.RECEIVED);
        return ticket;
    }
}
