package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.CreateListingPartnerRequest;
import com.bookfarmvilla.dto.request.ListingPartnerPropertyRequest;
import com.bookfarmvilla.dto.request.PropertyRequest;
import com.bookfarmvilla.dto.response.ListingPartnerAccountResponse;
import com.bookfarmvilla.dto.response.ListingPartnerBookingHistoryResponse;
import com.bookfarmvilla.dto.response.ListingPartnerPropertyResponse;
import com.bookfarmvilla.dto.response.PropertyResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PropertyType;
import com.bookfarmvilla.entity.enums.Role;
import com.bookfarmvilla.exception.AccountLockedException;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.exception.DuplicateResourceException;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import com.bookfarmvilla.repository.ReferralEarningRepository;
import com.bookfarmvilla.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ListingPartnerServiceTest {

    private static final String LISTING_PARTNER_ID = "listing-1";
    // Tiny valid JPEG/PNG headers for photo validation tests (no real document).
    private static final String JPEG = "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAAgGBgcGBQgHBwcJCQgKDBQNDAsLDBkSEw8UHRofHh0aHBwgJC4nICIsIxwcKDcpLDAxNDQ0Hyc5PTgyPC4zNDL/2wBDAQkJCQwLDBgNDRgyIRwhMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjL/wAARCAACAAIDASIAAhEBAxEB/8QAHwAAAQUBAQEBAQEAAAAAAAAAAAECAwQFBgcICQoL/8QAtRAAAgEDAwIEAwUFBAQAAAF9AQIDAAQRBRIhMUEGE1FhByJxFDKBkaEII0KxwRVS0fAkM2JyggkKFhcYGRolJicoKSo0NTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqDhIWGh4iJipKTlJWWl5iZmqKjpKWmp6ipqrKztLW2t7i5usLDxMXGx8jJytLT1NXW19jZ2uHi4+Tl5ufo6erx8vP09fb3+Pn6/8QAHwEAAwEBAQEBAQEBAQAAAAAAAAECAwQFBgcICQoL/8QAtREAAgECBAQDBAcFBAQAAQJ3AAECAxEEBSExBhJBUQdhcRMiMoEIFEKRobHBCSMzUvAVYnLRChYkNOEl8RcYGRomJygpKjU2Nzg5OkNERUZHSElKU1RVVldYWVpjZGVmZ2hpanN0dXZ3eHl6goOEhYaHiImKkpOUlZaXmJmaoqOkpaanqKmqsrO0tba3uLm6wsPExcbHyMnK0tPU1dbX2Nna4uPk5ebn6Onq8vP09fb3+Pn6/9oADAMBAAIRAxEAPwD3+iiigD//2Q==";
    private static final String PNG = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAIAAAD91JpzAAAAFklEQVR4nGP8//8/AwMDEwMDAwMDAwAkBgMB/DXemwAAAABJRU5ErkJggg==";
    private static final String PDF = "data:application/pdf;base64,JVBERi0xLjQKMSAwIG9iajw8L1R5cGUvQ2F0YWxvZz4+ZW5kb2JqCnRyYWlsZXI8PC9Sb290IDEgMCBSPj4KJSVFT0Y=";
    private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");

    @Mock
    private UserRepository userRepository;

    @Mock
    private PropertyRepository propertyRepository;

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private ReferralEarningRepository referralEarningRepository;

    @Mock
    private PropertyService propertyService;

    @Mock
    private MobilePartnerService mobilePartnerService;

    @Mock
    private PasswordEncoder passwordEncoder;

    private ListingPartnerService service;

    @BeforeEach
    void setUp() {
        service = new ListingPartnerService(userRepository, propertyRepository, bookingRepository,
                referralEarningRepository, propertyService, mobilePartnerService, passwordEncoder,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void adminCreatesListingPartnerWithNormalizedMobileAndNoPasswordInResponse() {
        when(userRepository.findByEmail("lister@example.com")).thenReturn(Optional.empty());
        when(userRepository.findByPhone("9812345678")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("secret123")).thenReturn("hash");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            user.setId("new-1");
            return user;
        });

        ListingPartnerAccountResponse response = service.createAccount(
                new CreateListingPartnerRequest("Lister", "lister@example.com", "+91 98123 45678", "secret123", null, null, null));

        assertEquals(Role.LISTING_PARTNER, response.role());
        assertEquals("9812345678", response.mobile());
        assertFalse(response.closed());
        assertTrue(response.active());
        assertEquals("APPROVED", response.approvalStatus());
    }

    @Test
    void publicSignUpStaysWaitingAndNotActive() {
        when(userRepository.findByEmail("lister@example.com")).thenReturn(Optional.empty());
        when(userRepository.findByPhone("9812345678")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("secret123")).thenReturn("hash");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ListingPartnerAccountResponse response = service.signUp(
                new CreateListingPartnerRequest("Lister", "Lister@Example.com", "9812345678", "secret123", JPEG, JPEG, PNG, PDF));

        assertEquals("WAITING", response.approvalStatus());
        assertTrue(response.waiting());
        assertFalse(response.active());
        assertFalse(response.closed());
        assertTrue(response.aadhaarUploaded());
        assertTrue(response.policeVerificationUploaded());
        assertTrue(response.profilePhoto().startsWith("data:image/jpeg;base64,"));
    }

    @Test
    void signUpAcceptsAadhaarPhotosAndPoliceVerificationPdf() {
        when(userRepository.findByEmail("lister@example.com")).thenReturn(Optional.empty());
        when(userRepository.findByPhone("9812345678")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("secret123")).thenReturn("hash");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ListingPartnerAccountResponse response = service.signUp(
                new CreateListingPartnerRequest("Lister", "lister@example.com", "9812345678", "secret123", JPEG, JPEG, PNG, PDF));

        assertTrue(response.aadhaarUploaded());
        assertTrue(response.aadhaarBackUploaded());
        assertTrue(response.policeVerificationUploaded());
    }

    @Test
    void signUpWithoutAadhaarBackIsRejected() {
        assertThrows(BadRequestException.class, () -> service.signUp(
                new CreateListingPartnerRequest("Lister", "lister@example.com", "9812345678",
                        "secret123", JPEG, null, PNG, PDF)));
        // PDF instead of photo for Aadhaar back is also rejected.
        assertThrows(BadRequestException.class, () -> service.signUp(
                new CreateListingPartnerRequest("Lister", "lister@example.com", "9812345678",
                        "secret123", JPEG, PDF, PNG, PDF)));
        // Photo instead of PDF for Police Verification is also rejected.
        assertThrows(BadRequestException.class, () -> service.signUp(
                new CreateListingPartnerRequest("Lister", "lister@example.com", "9812345678",
                        "secret123", JPEG, JPEG, PNG, JPEG)));
        verify(userRepository, never()).save(any());
    }

    @Test
    void signUpRejectsPdfAsProfilePhoto() {
        assertThrows(BadRequestException.class, () -> service.signUp(
                new CreateListingPartnerRequest("Lister", "lister@example.com", "9812345678", "secret123", JPEG, PDF, JPEG)));
        verify(userRepository, never()).save(any());
    }

    @Test
    void signUpWithoutPhotosIsRejected() {
        assertThrows(BadRequestException.class, () -> service.signUp(
                new CreateListingPartnerRequest("Lister", "lister@example.com", "9812345678", "secret123", null, PNG, JPEG)));
        assertThrows(BadRequestException.class, () -> service.signUp(
                new CreateListingPartnerRequest("Lister", "lister@example.com", "9812345678", "secret123", JPEG, "  ", JPEG)));
        assertThrows(BadRequestException.class, () -> service.signUp(
                new CreateListingPartnerRequest("Lister", "lister@example.com", "9812345678", "secret123",
                        "data:image/jpeg;base64,aGVsbG8=", PNG, JPEG)));
        assertThrows(BadRequestException.class, () -> service.signUp(
                new CreateListingPartnerRequest("Lister", "lister@example.com", "9812345678", "secret123",
                        JPEG, PNG, null)));
        verify(userRepository, never()).save(any());
    }

    @Test
    void aadhaarImageServedOnlyThroughServiceLookup() {
        User user = listingPartner(false);
        user.setListingAadhaarImage(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1});
        user.setListingAadhaarContentType("image/jpeg");
        when(userRepository.findById(LISTING_PARTNER_ID)).thenReturn(Optional.of(user));

        ListingPartnerService.DecodedImage image = service.aadhaarImage(LISTING_PARTNER_ID);
        assertEquals("image/jpeg", image.contentType());
        assertEquals(4, image.bytes().length);
    }

    @Test
    void approveOpensAndRejectBlocksListingOnlyWaitingSignUp() {
        User user = listingPartner(false);
        user.setListingApprovalStatus("WAITING");
        when(userRepository.findById(LISTING_PARTNER_ID)).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        assertTrue(service.approveAccount(LISTING_PARTNER_ID).active());
        user.setListingApprovalStatus("WAITING");
        ListingPartnerAccountResponse rejected = service.rejectAccount(LISTING_PARTNER_ID);
        assertEquals("REJECTED", rejected.approvalStatus());
        // Not closed: customer/partner OTP login on same mobile must work.
        assertFalse(rejected.closed());
        assertFalse(rejected.active());
    }

    @Test
    void duplicateMobileIsRejected() {
        User existingListing = new User();
        existingListing.setRole(Role.LISTING_PARTNER);
        when(userRepository.findByPhone("9812345678")).thenReturn(Optional.of(existingListing));

        assertThrows(DuplicateResourceException.class, () -> service.createAccount(
                new CreateListingPartnerRequest("Lister", "lister@example.com", "9812345678", "secret123", null, null, null)));
        verify(userRepository, never()).save(any());
    }

    @Test
    void signUpUpgradesExistingCustomerAccountOnSameMobile() {
        User customer = new User();
        customer.setId("customer-1");
        customer.setName("Customer");
        customer.setEmail("9812345678@mobile.bookfarmvilla.local");
        customer.setPhone("9812345678");
        customer.setRole(Role.GUEST);
        when(userRepository.findByPhone("9812345678")).thenReturn(Optional.of(customer));
        when(userRepository.findByEmail("lister@example.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("secret123")).thenReturn("hash");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ListingPartnerAccountResponse response = service.signUp(
                new CreateListingPartnerRequest("Lister", "lister@example.com", "9812345678", "secret123", JPEG, JPEG, PNG, PDF));

        assertEquals("customer-1", response.id());
        assertEquals(Role.LISTING_PARTNER, response.role());
        assertEquals("WAITING", response.approvalStatus());
        assertEquals("lister@example.com", customer.getEmail());
    }

    @Test
    void duplicateEmailIsRejected() {
        User other = new User();
        other.setId("other-1");
        when(userRepository.findByPhone("9812345678")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("lister@example.com")).thenReturn(Optional.of(other));

        assertThrows(DuplicateResourceException.class, () -> service.signUp(
                new CreateListingPartnerRequest("Lister", "lister@example.com", "9812345678", "secret123", JPEG, JPEG, PNG, PDF)));
        verify(userRepository, never()).save(any());
    }

    @Test
    void rejectedApplicantCanApplyAgainWithSameEmailAndMobile() {
        User rejected = listingPartner(false);
        rejected.setListingApprovalStatus("REJECTED");
        rejected.setFailedLoginAttempts(3);
        when(userRepository.findByPhone("9812345678")).thenReturn(Optional.of(rejected));
        when(userRepository.findByEmail("lister@example.com")).thenReturn(Optional.of(rejected));
        when(passwordEncoder.encode("secret123")).thenReturn("new-hash");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ListingPartnerAccountResponse response = service.signUp(
                new CreateListingPartnerRequest("Lister Again", "lister@example.com", "9812345678",
                        "secret123", JPEG, JPEG, PNG, PDF));

        // Same record back to WAITING with new documents, not a duplicate.
        assertEquals(LISTING_PARTNER_ID, response.id());
        assertEquals("WAITING", response.approvalStatus());
        assertTrue(response.waiting());
        assertFalse(response.active());
        assertTrue(response.aadhaarUploaded());
        assertTrue(response.aadhaarBackUploaded());
        assertTrue(response.policeVerificationUploaded());
        assertEquals("new-hash", rejected.getPasswordHash());
        assertEquals(0, rejected.getFailedLoginAttempts());
    }

    @Test
    void rejectedApplicantCanApplyAgainWithSameEmailAndNewMobile() {
        User rejected = listingPartner(false);
        rejected.setListingApprovalStatus("REJECTED");
        when(userRepository.findByPhone("9899999999")).thenReturn(Optional.empty());
        when(userRepository.findByEmail("lister@example.com")).thenReturn(Optional.of(rejected));
        when(passwordEncoder.encode("secret123")).thenReturn("new-hash");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ListingPartnerAccountResponse response = service.signUp(
                new CreateListingPartnerRequest("Lister", "lister@example.com", "9899999999",
                        "secret123", JPEG, JPEG, PNG, PDF));

        assertEquals(LISTING_PARTNER_ID, response.id());
        assertEquals("WAITING", response.approvalStatus());
        assertEquals("9899999999", response.mobile());
    }

    @Test
    void approvedAndWaitingApplicantsCannotApplyAgain() {
        User approved = listingPartner(false);
        approved.setListingApprovalStatus("APPROVED");
        when(userRepository.findByPhone("9812345678")).thenReturn(Optional.of(approved));
        when(userRepository.findByEmail("lister@example.com")).thenReturn(Optional.of(approved));

        DuplicateResourceException approvedError = assertThrows(DuplicateResourceException.class,
                () -> service.signUp(new CreateListingPartnerRequest(
                        "Lister", "lister@example.com", "9812345678", "secret123",
                        JPEG, JPEG, PNG, PDF)));
        assertTrue(approvedError.getMessage().contains("already approved"));

        User waiting = listingPartner(false);
        waiting.setListingApprovalStatus("WAITING");
        when(userRepository.findByPhone("9812345678")).thenReturn(Optional.of(waiting));
        when(userRepository.findByEmail("lister@example.com")).thenReturn(Optional.of(waiting));

        DuplicateResourceException waitingError = assertThrows(DuplicateResourceException.class,
                () -> service.signUp(new CreateListingPartnerRequest(
                        "Lister", "lister@example.com", "9812345678", "secret123",
                        JPEG, JPEG, PNG, PDF)));
        assertTrue(waitingError.getMessage().contains("already waiting for approval"));
        verify(userRepository, never()).save(any());
    }

    @Test
    void closeAndActivateToggleAccountClosed() {
        User user = listingPartner(false);
        when(userRepository.findById(LISTING_PARTNER_ID)).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        assertTrue(service.closeAccount(LISTING_PARTNER_ID).closed());
        assertFalse(service.activateAccount(LISTING_PARTNER_ID).closed());
    }

    @Test
    void submittedPropertyWaitsForApprovalWithOwnerCreatedAndSubmitterAsListingReferrer() {
        User submitter = listingPartner(false);
        when(userRepository.findById(LISTING_PARTNER_ID)).thenReturn(Optional.of(submitter));
        when(userRepository.findFirstByPhoneInOrderByCreatedAtAsc(
                List.of("9811111111", "+919811111111", "919811111111")))
                .thenReturn(Optional.empty());
        when(passwordEncoder.encode(anyString())).thenReturn("hash");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User owner = invocation.getArgument(0);
            owner.setId("owner-1");
            return owner;
        });
        when(mobilePartnerService.nextCodeTitle(PropertyType.WEDDING_LAWN)).thenReturn("Wedding Lawn 3206");
        when(propertyService.create(any(PropertyRequest.class))).thenReturn(createdPropertyResponse());
        Property property = submittedPropertyEntity();
        when(propertyRepository.findById("property-1")).thenReturn(Optional.of(property));
        when(propertyRepository.save(any(Property.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ListingPartnerPropertyResponse response = service.submitProperty(LISTING_PARTNER_ID, propertyRequest());

        ArgumentCaptor<PropertyRequest> captor = ArgumentCaptor.forClass(PropertyRequest.class);
        verify(propertyService).create(captor.capture());
        assertEquals(ListingStatus.PENDING_APPROVAL, captor.getValue().status());
        assertEquals("Wedding Lawn 3206", captor.getValue().title());
        assertEquals("9822222222", captor.getValue().contactPhone());
        assertEquals(LISTING_PARTNER_ID, property.getListingReferrerUser().getId());
        assertEquals("9812345678", property.getListingReferrerPhone());
        assertEquals("9811111111", property.getOwnerUser().getPhone());
        // Form me dala owner number property par bhi save hota hai,
        // taaki login/Your Listed par number gayab na ho.
        assertEquals("9811111111", property.getOwnerMobile());
        assertEquals("9811111111", response.ownerMobile());
        assertEquals(Role.GUEST, property.getOwnerUser().getRole());
        assertEquals(Boolean.TRUE, property.getPricePerPlate());
        assertEquals("Sector 135", response.area());
        assertEquals("Owner Name", response.ownerName());
        assertEquals("Contact Name", response.contactName());
        assertEquals(ListingStatus.PENDING_APPROVAL, response.status());
    }

    @Test
    void existingOwnerAccountIsReusedUnchanged() {
        User submitter = listingPartner(false);
        User existingOwner = new User();
        existingOwner.setId("owner-9");
        existingOwner.setName("Existing Owner");
        existingOwner.setPhone("9811111111");
        existingOwner.setRole(Role.GUEST);
        when(userRepository.findById(LISTING_PARTNER_ID)).thenReturn(Optional.of(submitter));
        when(userRepository.findFirstByPhoneInOrderByCreatedAtAsc(
                List.of("9811111111", "+919811111111", "919811111111")))
                .thenReturn(Optional.of(existingOwner));
        when(mobilePartnerService.nextCodeTitle(PropertyType.WEDDING_LAWN)).thenReturn("Wedding Lawn 3206");
        when(propertyService.create(any(PropertyRequest.class))).thenReturn(createdPropertyResponse());
        Property property = submittedPropertyEntity();
        when(propertyRepository.findById("property-1")).thenReturn(Optional.of(property));
        when(propertyRepository.save(any(Property.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.submitProperty(LISTING_PARTNER_ID, propertyRequest());

        assertEquals("owner-9", property.getOwnerUser().getId());
        verify(userRepository, never()).save(any());
    }

    @Test
    void closedListingPartnerCannotSubmit() {
        when(userRepository.findById(LISTING_PARTNER_ID)).thenReturn(Optional.of(listingPartner(true)));

        assertThrows(AccountLockedException.class,
                () -> service.submitProperty(LISTING_PARTNER_ID, propertyRequest()));
        verify(propertyService, never()).create(any());
    }

    @Test
    void bookingHistoryComputesOnePercentOfVenueAmountAndAvailability() {
        when(userRepository.findById(LISTING_PARTNER_ID)).thenReturn(Optional.of(listingPartner(false)));
        Booking completed = booking("booking-1", BookingStatus.COMPLETED,
                LocalDate.of(2026, 12, 20), "11800", "1800");
        Booking cancelled = booking("booking-2", BookingStatus.CANCELLED,
                LocalDate.of(2026, 12, 21), "11800", "1800");
        when(bookingRepository.findByPropertyListingReferrerUserId(LISTING_PARTNER_ID))
                .thenReturn(List.of(completed, cancelled));
        when(referralEarningRepository.findByEarnerUserId(LISTING_PARTNER_ID)).thenReturn(List.of());

        List<ListingPartnerBookingHistoryResponse> history = service.bookingHistory(LISTING_PARTNER_ID);

        assertEquals(2, history.size());
        assertEquals(new BigDecimal("10000.00"), history.get(0).venueAmount());
        assertEquals(new BigDecimal("100.00"), history.get(0).earning());
        assertTrue(history.get(0).available());
        assertEquals("Original Lawn", history.get(0).propertyName());
        assertEquals(BigDecimal.ZERO, history.get(1).earning());
        assertFalse(history.get(1).available());
    }

    @Test
    void bookingHistoryUnpaidAndRefundedEarnNothing() {
        when(userRepository.findById(LISTING_PARTNER_ID)).thenReturn(Optional.of(listingPartner(false)));
        Booking unpaid = booking("booking-3", BookingStatus.CONFIRMED,
                LocalDate.of(2026, 12, 22), "11800", "1800");
        unpaid.setPaymentStatus(PaymentStatus.UNPAID);
        Booking refunded = booking("booking-4", BookingStatus.CONFIRMED,
                LocalDate.of(2026, 12, 23), "11800", "1800");
        refunded.setPaymentStatus(PaymentStatus.REFUNDED);
        when(bookingRepository.findByPropertyListingReferrerUserId(LISTING_PARTNER_ID))
                .thenReturn(List.of(unpaid, refunded));
        when(referralEarningRepository.findByEarnerUserId(LISTING_PARTNER_ID)).thenReturn(List.of());

        List<ListingPartnerBookingHistoryResponse> history = service.bookingHistory(LISTING_PARTNER_ID);

        assertEquals(PaymentStatus.UNPAID, history.get(0).paymentStatus());
        assertEquals(BigDecimal.ZERO, history.get(0).earning());
        assertFalse(history.get(0).available());
        assertEquals(PaymentStatus.REFUNDED, history.get(1).paymentStatus());
        assertEquals(BigDecimal.ZERO, history.get(1).earning());
        assertFalse(history.get(1).available());
    }

    private User listingPartner(boolean closed) {
        User user = new User();
        user.setId(LISTING_PARTNER_ID);
        user.setName("Lister");
        user.setEmail("lister@example.com");
        user.setPhone("9812345678");
        user.setRole(Role.LISTING_PARTNER);
        user.setAccountClosed(closed);
        return user;
    }

    private ListingPartnerPropertyRequest propertyRequest() {
        return new ListingPartnerPropertyRequest(
                "Original Lawn", "Nice lawn", PropertyType.WEDDING_LAWN,
                "Main road", "Sector 135", "Noida", 28.5, 77.3,
                new BigDecimal("1500"), new BigDecimal("2000"), 500, 100,
                new BigDecimal("500"), 4, null,
                "Owner Name", "9811111111", "Contact Name", "9822222222",
                List.of("Parking"), List.of("https://res.cloudinary.com/demo/image/upload/a.jpg"));
    }

    private PropertyResponse createdPropertyResponse() {
        return new PropertyResponse("property-1", "wedding-lawn-3206", "Wedding Lawn 3206",
                "Nice lawn", PropertyType.WEDDING_LAWN, "Main road", "Noida", 28.5, 77.3,
                new BigDecimal("1500"), new BigDecimal("1500"), 500, "9822222222",
                ListingStatus.PENDING_APPROVAL, Set.of("Parking"), List.of(), 0.0,
                NOW, NOW, null);
    }

    private Property submittedPropertyEntity() {
        Property property = new Property();
        property.setId("property-1");
        property.setTitle("Wedding Lawn 3206");
        property.setOriginalPropertyName("Original Lawn");
        property.setType(PropertyType.WEDDING_LAWN);
        property.setCity("Noida");
        property.setStartingPrice(new BigDecimal("1500"));
        property.setContactPhone("9822222222");
        property.setStatus(ListingStatus.PENDING_APPROVAL);
        return property;
    }

    private Booking booking(String id, BookingStatus status, LocalDate date,
                            String amount, String gst) {
        Property property = submittedPropertyEntity();
        Booking booking = new Booking();
        booking.setId(id);
        booking.setBookingNumber("BFV-" + id);
        booking.setProperty(property);
        booking.setStatus(status);
        booking.setPaymentStatus(PaymentStatus.PARTIALLY_PAID);
        booking.setBookingDate(date);
        booking.setCheckInDate(date);
        booking.setCheckOutDate(date.plusDays(1));
        booking.setAmount(new BigDecimal(amount));
        booking.setGstAmount(new BigDecimal(gst));
        booking.setDiscountAmount(BigDecimal.ZERO);
        return booking;
    }

    @Test
    void signUpRejectsPdfWithEmbeddedScript() {
        String evilPdf = "data:application/pdf;base64," + java.util.Base64.getEncoder()
                .encodeToString("%PDF-1.4 /OpenAction /JavaScript %%EOF"
                        .getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
        assertThrows(BadRequestException.class, () -> service.signUp(
                new CreateListingPartnerRequest("Lister", "lister@example.com", "9812345678",
                        "secret123", JPEG, JPEG, PNG, evilPdf)));
    }

    @Test
    void signUpAcceptsNormalPdfWithFormAndBinaryStream() {
        // Normal government-style PDF: /AcroForm dictionary plus binary
        // stream bytes that happen to contain "/aa" and "/js" must pass.
        String normalPdf = "data:application/pdf;base64," + java.util.Base64.getEncoder()
                .encodeToString(("%PDF-1.4\n1 0 obj<</Type/Catalog/AcroForm 2 0 R>>endobj\n"
                        + "3 0 obj<</Length 20>>stream\n/aa/js binary bytes\nendstream endobj\n"
                        + "trailer<</Root 1 0 R>>\n%%EOF")
                        .getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
        when(userRepository.findByEmail("lister@example.com")).thenReturn(Optional.empty());
        when(userRepository.findByPhone("9812345678")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("secret123")).thenReturn("hash");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        ListingPartnerAccountResponse response = service.signUp(
                new CreateListingPartnerRequest("Lister", "lister@example.com", "9812345678",
                        "secret123", JPEG, JPEG, PNG, normalPdf));
        org.junit.jupiter.api.Assertions.assertTrue(response.policeVerificationUploaded());
    }

    @Test
    void uploadSecurityRejectsNonCloudinaryAndSvgUrls() {
        assertThrows(BadRequestException.class, () ->
                UploadSecurity.validateCloudinaryImageUrls(
                        java.util.List.of("https://example.com/photo.jpg")));
        assertThrows(BadRequestException.class, () ->
                UploadSecurity.validateCloudinaryImageUrls(
                        java.util.List.of("https://res.cloudinary.com/demo/image/upload/x.svg")));
        UploadSecurity.validateCloudinaryImageUrls(
                java.util.List.of("https://res.cloudinary.com/demo/image/upload/x.jpg"), "demo");
        // Another Cloudinary account's photo is not ours: reject.
        assertThrows(BadRequestException.class, () ->
                UploadSecurity.validateCloudinaryImageUrls(
                        java.util.List.of("https://res.cloudinary.com/other/image/upload/x.jpg"), "demo"));
        assertThrows(BadRequestException.class, () ->
                UploadSecurity.validateCloudinaryImageUrls(
                        java.util.List.of("https://res.cloudinary.com/demo/image/upload/x.jpg?f=svg"), "demo"));
        assertThrows(BadRequestException.class, () ->
                UploadSecurity.validateCloudinaryImageUrls(
                        java.util.List.of("data:image/svg+xml;base64,PHN2Zz4="), "demo"));
    }
}
