package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.response.MobilePartnerBookingResponse;
import com.bookfarmvilla.dto.response.MobilePartnerPropertyResponse;
import com.bookfarmvilla.dto.response.PageResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.entity.enums.PropertyType;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.dto.request.LinkPropertyOwnerRequest;
import com.bookfarmvilla.dto.request.MobilePartnerPropertyRequest;
import com.bookfarmvilla.dto.request.PartnerPropertyPriceRequest;
import com.bookfarmvilla.dto.request.PropertyRequest;
import com.bookfarmvilla.dto.response.PropertyResponse;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.entity.PartnerEarning;
import com.bookfarmvilla.entity.ReferralEarning;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.repository.PartnerEarningRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import com.bookfarmvilla.repository.ReferralEarningRepository;
import com.bookfarmvilla.repository.UserRepository;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MobilePartnerServiceTest {

    private static final String PARTNER_ID = "partner-1";
    private static final String OTHER_PARTNER_ID = "partner-2";

    @Mock
    private PropertyRepository propertyRepository;

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PropertyService propertyService;

    @Mock
    private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    @Mock
    private PartnerEarningRepository partnerEarningRepository;

    @Mock
    private ReferralEarningRepository referralEarningRepository;

    @Mock
    private Clock clock;

    @InjectMocks
    private MobilePartnerService service;

    @Test
    void propertiesAreScopedToLoggedInPartner() {
        Pageable pageable = PageRequest.of(0, 20);
        when(propertyRepository.findByOwnerUserId(PARTNER_ID, pageable))
                .thenReturn(new PageImpl<>(List.of(property()), pageable, 1));

        PageResponse<MobilePartnerPropertyResponse> response =
                service.listOwnProperties(PARTNER_ID, pageable);

        assertEquals(1, response.totalElements());
        assertEquals("property-1", response.content().get(0).id());
        // Edit form reopens filled: owner sees own original name + contact.
        assertEquals("My Original Farm", response.content().get(0).originalPropertyName());
        assertEquals("Contact Person", response.content().get(0).contactName());
        // Linked old website property: saara purana data Edit form ke liye
        // wapas aana chahiye, khaali nahi (28 Dec Farmhouse 1335 case).
        assertEquals("Old saved description", response.content().get(0).description());
        assertEquals("Old Area", response.content().get(0).area());
        assertEquals("Old full address, Village road", response.content().get(0).address());
        assertEquals("Old Owner", response.content().get(0).ownerName());
        assertEquals("9811111111", response.content().get(0).ownerMobile());
        assertEquals(new BigDecimal("12000"), response.content().get(0).endingPrice());
        assertEquals(4, response.content().get(0).bedrooms());
        assertEquals(28.61, response.content().get(0).latitude());
        assertEquals(77.20, response.content().get(0).longitude());
        assertEquals(List.of("Swimming Pool"), response.content().get(0).amenities());
        assertEquals(List.of("https://img.example/old.jpg"),
                response.content().get(0).imageUrls());
        verify(propertyRepository).findByOwnerUserId(PARTNER_ID, pageable);
        verify(propertyRepository, never()).findByOwnerUserId(eq(OTHER_PARTNER_ID), any());
    }

    @Test
    void partnerWithNoAssignedPropertiesGetsEmptyList() {
        Pageable pageable = PageRequest.of(0, 20);
        when(propertyRepository.findByOwnerUserId(OTHER_PARTNER_ID, pageable))
                .thenReturn(new PageImpl<>(List.of(), pageable, 0));

        PageResponse<MobilePartnerPropertyResponse> response =
                service.listOwnProperties(OTHER_PARTNER_ID, pageable);

        assertEquals(0, response.totalElements());
    }

    @Test
    void ownerLoginClaimsPropertySubmittedWithThatOwnerMobile() {
        // Listing Partner app me owner number dala tha, par owner link
        // miss tha: owner usi number se login kare to property uske
        // Partner Mode me jud kar dikhni chahiye.
        Pageable pageable = PageRequest.of(0, 20);
        User owner = new User();
        owner.setId(PARTNER_ID);
        owner.setPhone("9811111111");
        Property submitted = property();
        submitted.setOwnerMobile("9811111111");
        submitted.setOwnerUser(null);
        when(userRepository.findById(PARTNER_ID)).thenReturn(Optional.of(owner));
        when(propertyRepository.findByOwnerMobile("9811111111"))
                .thenReturn(List.of(submitted));
        when(propertyRepository.save(any(Property.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        when(propertyRepository.findByOwnerUserId(PARTNER_ID, pageable))
                .thenReturn(new PageImpl<>(List.of(submitted), pageable, 1));

        PageResponse<MobilePartnerPropertyResponse> response =
                service.listOwnProperties(PARTNER_ID, pageable);

        assertEquals(1, response.totalElements());
        assertEquals(owner, submitted.getOwnerUser());
    }

    @Test
    void bookingsAreScopedToLoggedInPartnersProperties() {
        Pageable pageable = PageRequest.of(0, 20);
        when(clock.instant()).thenReturn(Instant.parse("2026-12-28T08:30:00Z"));
        when(bookingRepository.findByPropertyOwnerUserId(PARTNER_ID, pageable))
                .thenReturn(new PageImpl<>(List.of(booking()), pageable, 1));

        PageResponse<MobilePartnerBookingResponse> response =
                service.listOwnBookings(PARTNER_ID, pageable);

        assertEquals(1, response.totalElements());
        assertEquals("booking-1", response.content().get(0).id());
        assertEquals("Customer One", response.content().get(0).customerName());
        assertEquals(new BigDecimal("6000"), response.content().get(0).balanceAmount());
        verify(bookingRepository).findByPropertyOwnerUserId(PARTNER_ID, pageable);
        verify(bookingRepository, never()).findByPropertyOwnerUserId(eq(OTHER_PARTNER_ID), any());
    }

    @Test
    void partnerWithNoPropertyBookingsGetsEmptyList() {
        Pageable pageable = PageRequest.of(0, 20);
        when(clock.instant()).thenReturn(Instant.parse("2026-12-28T08:30:00Z"));
        when(bookingRepository.findByPropertyOwnerUserId(OTHER_PARTNER_ID, pageable))
                .thenReturn(new PageImpl<>(List.of(), pageable, 0));

        PageResponse<MobilePartnerBookingResponse> response =
                service.listOwnBookings(OTHER_PARTNER_ID, pageable);

        assertEquals(0, response.totalElements());
    }

    private Property property() {
        Property property = new Property();
        property.setId("property-1");
        property.setSlug("farm-house");
        property.setTitle("Farm House");
        property.setType(PropertyType.FARMHOUSE);
        property.setCity("Gurugram");
        property.setStartingPrice(new BigDecimal("10000"));
        property.setCapacity(20);
        property.setOriginalPropertyName("My Original Farm");
        property.setContactName("Contact Person");
        property.setContactPhone("9876543210");
        property.setStatus(ListingStatus.ACTIVE);
        property.setDescription("Old saved description");
        property.setArea("Old Area");
        property.setAddress("Old full address, Village road");
        property.setOwnerName("Old Owner");
        property.setOwnerMobile("9811111111");
        property.setEndingPrice(new BigDecimal("12000"));
        property.setBedrooms(4);
        property.setLatitude(28.61);
        property.setLongitude(77.20);
        com.bookfarmvilla.entity.Amenity pool = new com.bookfarmvilla.entity.Amenity();
        pool.setName("Swimming Pool");
        property.setAmenities(java.util.Set.of(pool));
        com.bookfarmvilla.entity.PropertyImage image =
                new com.bookfarmvilla.entity.PropertyImage();
        image.setUrl("https://img.example/old.jpg");
        image.setPrimary(true);
        property.setImages(List.of(image));
        return property;
    }

    private Booking booking() {
        Booking booking = new Booking();
        booking.setId("booking-1");
        booking.setBookingNumber("BFV-1");
        booking.setCustomerName("Customer One");
        booking.setCustomerPhone("9876543210");
        booking.setProperty(property());
        booking.setListingType(PropertyType.FARMHOUSE);
        booking.setBookingDate(LocalDate.of(2026, 12, 24));
        booking.setCheckInDate(LocalDate.of(2026, 12, 30));
        booking.setCheckOutDate(LocalDate.of(2026, 12, 31));
        booking.setAmount(new BigDecimal("10000"));
        booking.setAdvanceAmount(new BigDecimal("4000"));
        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setPaymentStatus(PaymentStatus.PARTIALLY_PAID);
        return booking;
    }

    @Test
    void submittedPropertyGoesToWaitingApprovalWithAutoCodeAndOwner() {
        User owner = new User();
        owner.setId(PARTNER_ID);
        when(userRepository.findById(PARTNER_ID)).thenReturn(Optional.of(owner));
        // Bedroom-suffix titles count too: 1343 is taken, next is 1344,
        // never a code that is already registered.
        when(propertyRepository.findTitlesByType(PropertyType.FARMHOUSE))
                .thenReturn(List.of("Farmhouse 1329", "Farmhouse 1342 (4BHK)", "Farmhouse 1343 (2BHK)"));
        Property saved = property();
        saved.setTitle("Farmhouse 1344");
        saved.setStatus(ListingStatus.PENDING_APPROVAL);
        when(propertyService.create(any(PropertyRequest.class))).thenReturn(new PropertyResponse(
                "property-1", "farmhouse-1344", "Farmhouse 1344", null, PropertyType.FARMHOUSE,
                null, "Delhi", null, null, BigDecimal.valueOf(8000), BigDecimal.valueOf(8000),
                50, "9999999999", ListingStatus.PENDING_APPROVAL, null, List.of(), null, null, null, null));
        when(propertyRepository.findById("property-1")).thenReturn(Optional.of(saved));
        when(propertyRepository.save(any(Property.class))).thenAnswer(inv -> inv.getArgument(0));

        MobilePartnerPropertyResponse response = service.createOwnProperty(PARTNER_ID, request());

        ArgumentCaptor<PropertyRequest> captor = ArgumentCaptor.forClass(PropertyRequest.class);
        verify(propertyService).create(captor.capture());
        assertEquals("Farmhouse 1344", captor.getValue().title());
        assertEquals("My Original Farm", captor.getValue().originalPropertyName());
        assertEquals(ListingStatus.PENDING_APPROVAL, captor.getValue().status());
        assertEquals(owner, saved.getOwnerUser());
        assertEquals("Contact Person", saved.getContactName());
        assertEquals("Contact Person", response.contactName());
        assertEquals(ListingStatus.PENDING_APPROVAL, response.status());
    }

    @Test
    void editingAnotherPartnersPropertyIsNotFound() {
        Property other = property();
        User otherOwner = new User();
        otherOwner.setId(OTHER_PARTNER_ID);
        other.setOwnerUser(otherOwner);
        when(propertyRepository.findById("property-1")).thenReturn(Optional.of(other));

        assertThrows(ResourceNotFoundException.class,
                () -> service.updateOwnProperty(PARTNER_ID, "property-1", request()));
        verify(propertyService, never()).update(anyString(), any(PropertyRequest.class));
    }

    @Test
    void partnerChangesOwnPropertyPriceAndWeekendPrice() {
        Property own = property();
        User owner = new User();
        owner.setId(PARTNER_ID);
        own.setOwnerUser(owner);
        when(propertyRepository.findById("property-1")).thenReturn(Optional.of(own));
        when(propertyRepository.save(any(Property.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = service.updateOwnPropertyPrice(PARTNER_ID, "property-1",
                new PartnerPropertyPriceRequest(BigDecimal.valueOf(9000), BigDecimal.valueOf(12000)));

        assertEquals(BigDecimal.valueOf(9000), response.startingPrice());
        assertEquals(BigDecimal.valueOf(12000), response.weekendPrice());
    }

    @Test
    void partnerCannotChangeAnotherPartnersPrice() {
        Property other = property();
        User otherOwner = new User();
        otherOwner.setId(OTHER_PARTNER_ID);
        other.setOwnerUser(otherOwner);
        when(propertyRepository.findById("property-1")).thenReturn(Optional.of(other));

        assertThrows(ResourceNotFoundException.class, () -> service.updateOwnPropertyPrice(
                PARTNER_ID, "property-1",
                new PartnerPropertyPriceRequest(BigDecimal.valueOf(9000), null)));
    }

    @Test
    void adminLinksOldPropertyToPartnerMobile() {
        Property old = property();
        User partner = new User();
        partner.setId(PARTNER_ID);
        partner.setName("Partner");
        partner.setPhone("9876543210");
        when(propertyRepository.findById("property-1")).thenReturn(Optional.of(old));
        when(userRepository.findByPhone("9876543210")).thenReturn(Optional.of(partner));
        when(propertyRepository.save(any(Property.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = service.linkPropertyOwner("property-1",
                new LinkPropertyOwnerRequest("+91 98765 43210", "Partner"));

        assertEquals(PARTNER_ID, response.ownerUserId());
        assertEquals("9876543210", response.ownerMobile());
        assertEquals(partner, old.getOwnerUser());
    }

    @Test
    void editingOwnPropertySavesContactNameAndReturnsItForReopen() {
        Property own = property();
        User owner = new User();
        owner.setId(PARTNER_ID);
        own.setOwnerUser(owner);
        when(propertyRepository.findById("property-1")).thenReturn(Optional.of(own));
        when(propertyRepository.save(any(Property.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = service.updateOwnProperty(PARTNER_ID, "property-1", request());

        assertEquals("Contact Person", own.getContactName());
        assertEquals("Contact Person", response.contactName());
        assertEquals("My Original Farm", response.originalPropertyName());
        // Edit form me ending price nahi hai: purani website value mite nahi.
        assertEquals(new BigDecimal("12000"), own.getEndingPrice());
    }

    @Test
    void editingWithBlankContactNameKeepsSavedName() {
        Property own = property();
        User owner = new User();
        owner.setId(PARTNER_ID);
        own.setOwnerUser(owner);
        when(propertyRepository.findById("property-1")).thenReturn(Optional.of(own));
        when(propertyRepository.save(any(Property.class))).thenAnswer(inv -> inv.getArgument(0));
        var blankContact = new MobilePartnerPropertyRequest(
                "My Original Farm", "Nice place", PropertyType.FARMHOUSE, "Village road",
                "Delhi", 28.5, 77.2, BigDecimal.valueOf(8000), null, 50, "9999999999",
                null, List.of("Pool"), null);

        service.updateOwnProperty(PARTNER_ID, "property-1", blankContact);

        assertEquals("Contact Person", own.getContactName());
    }

    @Test
    void partnerAcceptsOwnConfirmedBookingOnce() {
        Booking own = booking();
        Instant now = Instant.parse("2026-12-28T08:00:00Z");
        when(bookingRepository.findOwnByIdOrNumber("BFV-1", PARTNER_ID)).thenReturn(Optional.of(own));
        when(clock.instant()).thenReturn(now);
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));

        var first = service.acceptOwnBooking(PARTNER_ID, "BFV-1");
        var second = service.acceptOwnBooking(PARTNER_ID, "BFV-1");

        assertEquals(now, first.partnerAcceptedAt());
        assertEquals(now, second.partnerAcceptedAt());
    }

    @Test
    void acceptAnotherPartnersBookingIsNotFound() {
        when(bookingRepository.findOwnByIdOrNumber("BFV-1", OTHER_PARTNER_ID))
                .thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class,
                () -> service.acceptOwnBooking(OTHER_PARTNER_ID, "BFV-1"));
    }

    @Test
    void checkInOnBookingDayAndCheckOutCompletesAndOpensMoneyImmediately() {
        Booking own = booking();
        own.setCheckInDate(LocalDate.of(2026, 12, 28));
        own.setCheckOutDate(LocalDate.of(2026, 12, 29));
        Instant now = Instant.parse("2026-12-28T08:30:00Z"); // 2:00 PM IST
        when(bookingRepository.findOwnByIdOrNumber("BFV-1", PARTNER_ID)).thenReturn(Optional.of(own));
        when(clock.instant()).thenReturn(now);
        when(clock.withZone(ZoneId.of("Asia/Kolkata")))
                .thenReturn(Clock.fixed(now, ZoneId.of("Asia/Kolkata")));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));

        var checkedIn = service.checkInOwnBooking(PARTNER_ID, "BFV-1");
        assertEquals(now, checkedIn.partnerCheckinAt());

        PartnerEarning earning = new PartnerEarning();
        earning.setLockedOpensAt(Instant.parse("2026-12-29T17:30:00Z"));
        ReferralEarning referral = new ReferralEarning();
        referral.setBooking(own);
        referral.setAvailableAt(Instant.parse("2026-12-29T17:30:00Z"));
        when(partnerEarningRepository.findByBookingId("booking-1")).thenReturn(Optional.of(earning));
        when(referralEarningRepository.findByBookingId("booking-1")).thenReturn(List.of(referral));

        var checkedOut = service.checkOutOwnBooking(PARTNER_ID, "BFV-1");
        assertEquals(now, checkedOut.partnerCheckoutAt());
        assertEquals(BookingStatus.COMPLETED, checkedOut.status());
        // Nitin rule: check-out tap opens every earning immediately -
        // partner locked 10% and referral/creator/listing alike.
        assertEquals(now, earning.getLockedOpensAt());
        assertEquals(now, referral.getAvailableAt());
    }

    @Test
    void checkInSchedulesUnlock36HoursAfterBookingDateIfNoCheckOut() {
        Booking own = booking();
        own.setCheckInDate(LocalDate.of(2026, 12, 28));
        own.setCheckOutDate(LocalDate.of(2026, 12, 29));
        Instant now = Instant.parse("2026-12-28T08:30:00Z");
        when(bookingRepository.findOwnByIdOrNumber("BFV-1", PARTNER_ID)).thenReturn(Optional.of(own));
        when(clock.instant()).thenReturn(now);
        when(clock.withZone(ZoneId.of("Asia/Kolkata")))
                .thenReturn(Clock.fixed(now, ZoneId.of("Asia/Kolkata")));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));
        PartnerEarning earning = new PartnerEarning();
        earning.setLockedOpensAt(Instant.parse("2026-12-29T17:30:00Z"));
        ReferralEarning referral = new ReferralEarning();
        referral.setBooking(own);
        referral.setAvailableAt(Instant.parse("2026-12-29T17:30:00Z"));
        when(partnerEarningRepository.findByBookingId("booking-1")).thenReturn(Optional.of(earning));
        when(referralEarningRepository.findByBookingId("booking-1")).thenReturn(List.of(referral));

        service.checkInOwnBooking(PARTNER_ID, "BFV-1");

        // Booking date 28 Dec 2:00 PM IST + 36 hours = 30 Dec 2:00 AM IST.
        assertEquals(now.plusSeconds(36 * 3600), earning.getLockedOpensAt());
        assertEquals(now.plusSeconds(36 * 3600), referral.getAvailableAt());
    }

    @Test
    void bookingAutoCompletes36HoursAfterBookingDateWithoutCheckOut() {
        Booking own = booking();
        own.setCheckInDate(LocalDate.of(2026, 12, 28));
        own.setCheckOutDate(LocalDate.of(2026, 12, 29));
        Instant checkin = Instant.parse("2026-12-28T08:30:00Z");
        own.setPartnerCheckinAt(checkin);
        Instant now = checkin.plusSeconds(37 * 3600);
        when(clock.instant()).thenReturn(now);
        when(bookingRepository.findAutoCompleteCandidates(
                        BookingStatus.CONFIRMED, LocalDate.of(2026, 12, 28)))
                .thenReturn(List.of(own));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));
        PartnerEarning earning = new PartnerEarning();
        earning.setLockedOpensAt(Instant.parse("2026-12-30T17:30:00Z"));
        when(partnerEarningRepository.findByBookingId("booking-1")).thenReturn(Optional.of(earning));
        when(referralEarningRepository.findByBookingId("booking-1")).thenReturn(List.of());

        int completed = service.completeBookingsCheckedInOver24Hours();

        assertEquals(1, completed);
        assertEquals(BookingStatus.COMPLETED, own.getStatus());
        assertEquals(null, own.getPartnerCheckoutAt());
        assertEquals(checkin.plusSeconds(36 * 3600), earning.getLockedOpensAt());
    }

    @Test
    void checkOutBeforeCheckInIsRejected() {
        Booking own = booking();
        when(bookingRepository.findOwnByIdOrNumber("BFV-1", PARTNER_ID)).thenReturn(Optional.of(own));
        assertThrows(BadRequestException.class,
                () -> service.checkOutOwnBooking(PARTNER_ID, "BFV-1"));
    }

    @Test
    void checkInBeforeBookingDateIsRejected() {
        Booking own = booking();
        Instant now = Instant.parse("2026-12-28T08:30:00Z");
        when(bookingRepository.findOwnByIdOrNumber("BFV-1", PARTNER_ID)).thenReturn(Optional.of(own));
        when(clock.withZone(ZoneId.of("Asia/Kolkata")))
                .thenReturn(Clock.fixed(now, ZoneId.of("Asia/Kolkata")));
        assertThrows(BadRequestException.class,
                () -> service.checkInOwnBooking(PARTNER_ID, "BFV-1"));
    }

    private MobilePartnerPropertyRequest request() {
        return new MobilePartnerPropertyRequest(
                "My Original Farm", "Nice place", PropertyType.FARMHOUSE, "Village road",
                "Delhi", 28.5, 77.2, BigDecimal.valueOf(8000), BigDecimal.valueOf(10000), 50, "9999999999",
                "Contact Person", List.of("Pool"), List.of("https://res.cloudinary.com/demo/image/upload/photo.jpg"));
    }
}
