package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.JoinWaitlistRequest;
import com.bookfarmvilla.dto.request.UpdateWaitlistStatusRequest;
import com.bookfarmvilla.dto.response.BookedDatesResponse;
import com.bookfarmvilla.entity.DateWaitlistEntry;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.WaitlistStatus;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.repository.DateWaitlistRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import com.bookfarmvilla.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DateWaitlistServiceTest {

    private static final String USER_ID = "user-1";
    private static final String PROPERTY_ID = "prop-1";
    private static final LocalDate DATE = LocalDate.of(2027, 1, 10);

    @Mock
    private DateWaitlistRepository waitlistRepository;
    @Mock
    private PropertyRepository propertyRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private PropertyAvailabilityService availabilityService;
    @Mock
    private Clock clock;

    @InjectMocks
    private DateWaitlistService service;

    @BeforeEach
    void setUp() {
        // 2026-12-27 10:00 IST.
        lenient().when(clock.instant()).thenReturn(Instant.parse("2026-12-27T04:30:00Z"));
    }

    @Test
    void joinBookedDateSavesWaitingEntry() {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user()));
        when(availabilityService.bookedDates(PROPERTY_ID, DATE, DATE))
                .thenReturn(new BookedDatesResponse(PROPERTY_ID, List.of(), List.of(DATE)));
        when(waitlistRepository.findByUser_IdAndProperty_IdAndWaitlistDate(USER_ID, PROPERTY_ID, DATE))
                .thenReturn(Optional.empty());
        when(propertyRepository.findById(PROPERTY_ID)).thenReturn(Optional.of(property()));
        when(waitlistRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.join(USER_ID, new JoinWaitlistRequest(PROPERTY_ID, DATE));

        assertEquals(PROPERTY_ID, response.propertyId());
        assertEquals(DATE, response.date());
        assertEquals(WaitlistStatus.WAITING, response.status());
        ArgumentCaptor<DateWaitlistEntry> captor = ArgumentCaptor.forClass(DateWaitlistEntry.class);
        verify(waitlistRepository).save(captor.capture());
        assertEquals(USER_ID, captor.getValue().getUser().getId());
    }

    @Test
    void joinFreeDateIsRejected() {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user()));
        when(availabilityService.bookedDates(PROPERTY_ID, DATE, DATE))
                .thenReturn(new BookedDatesResponse(PROPERTY_ID, List.of(), List.of()));
        when(waitlistRepository.findByUser_IdAndProperty_IdAndWaitlistDate(USER_ID, PROPERTY_ID, DATE))
                .thenReturn(Optional.empty());

        BadRequestException error = assertThrows(BadRequestException.class,
                () -> service.join(USER_ID, new JoinWaitlistRequest(PROPERTY_ID, DATE)));
        assertEquals("This date is available. You can book it now.", error.getMessage());
        verify(waitlistRepository, never()).save(any());
    }

    @Test
    void joinPastDateIsRejected() {
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user()));

        assertThrows(BadRequestException.class, () -> service.join(USER_ID,
                new JoinWaitlistRequest(PROPERTY_ID, LocalDate.of(2026, 12, 26))));
        verify(waitlistRepository, never()).save(any());
    }

    @Test
    void duplicateJoinReturnsExistingEntry() {
        DateWaitlistEntry existing = entry(WaitlistStatus.WAITING);
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user()));
        when(availabilityService.bookedDates(PROPERTY_ID, DATE, DATE))
                .thenReturn(new BookedDatesResponse(PROPERTY_ID, List.of(), List.of(DATE)));
        when(waitlistRepository.findByUser_IdAndProperty_IdAndWaitlistDate(USER_ID, PROPERTY_ID, DATE))
                .thenReturn(Optional.of(existing));

        var response = service.join(USER_ID, new JoinWaitlistRequest(PROPERTY_ID, DATE));

        assertEquals("entry-1", response.id());
        verify(waitlistRepository, never()).save(any());
    }

    @Test
    void rejoinClosedEntryReopensIt() {
        DateWaitlistEntry existing = entry(WaitlistStatus.CLOSED);
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user()));
        when(availabilityService.bookedDates(PROPERTY_ID, DATE, DATE))
                .thenReturn(new BookedDatesResponse(PROPERTY_ID, List.of(), List.of(DATE)));
        when(waitlistRepository.findByUser_IdAndProperty_IdAndWaitlistDate(USER_ID, PROPERTY_ID, DATE))
                .thenReturn(Optional.of(existing));
        when(waitlistRepository.save(existing)).thenReturn(existing);

        var response = service.join(USER_ID, new JoinWaitlistRequest(PROPERTY_ID, DATE));

        assertEquals(WaitlistStatus.WAITING, response.status());
    }

    @Test
    void removeOtherCustomersEntryReadsAsNotFound() {
        when(waitlistRepository.findByIdAndUser_Id("entry-1", USER_ID))
                .thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> service.removeOwn(USER_ID, "entry-1"));
        verify(waitlistRepository, never()).delete(any());
    }

    @Test
    void adminCanMarkNotified() {
        DateWaitlistEntry existing = entry(WaitlistStatus.WAITING);
        when(waitlistRepository.findById("entry-1")).thenReturn(Optional.of(existing));
        when(waitlistRepository.save(existing)).thenReturn(existing);

        var response = service.updateStatus("entry-1",
                new UpdateWaitlistStatusRequest(WaitlistStatus.NOTIFIED));

        assertEquals(WaitlistStatus.NOTIFIED, response.status());
        assertEquals("Farmhouse1564", response.propertyName());
        assertEquals("9999999999", response.customerMobile());
    }

    private User user() {
        User user = new User();
        user.setId(USER_ID);
        user.setName("Customer");
        user.setPhone("9999999999");
        return user;
    }

    private Property property() {
        Property property = new Property();
        property.setId(PROPERTY_ID);
        property.setTitle("Farmhouse1564");
        property.setSlug("farmhouse1564");
        return property;
    }

    private DateWaitlistEntry entry(WaitlistStatus status) {
        DateWaitlistEntry entry = new DateWaitlistEntry();
        entry.setId("entry-1");
        entry.setUser(user());
        entry.setProperty(property());
        entry.setWaitlistDate(DATE);
        entry.setStatus(status);
        return entry;
    }
}
