package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.PropertyRequest;
import com.bookfarmvilla.dto.response.PropertyCodeRow;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PropertyType;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.repository.AmenityRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PropertyServicePropertyCodeTest {

    @Mock
    private PropertyRepository propertyRepository;

    @Mock
    private AmenityRepository amenityRepository;

    @Mock
    private FlashSaleService flashSaleService;

    @InjectMocks
    private PropertyService propertyService;

    @Test
    void createWithAlreadyRegisteredCodeIsRejected() {
        when(propertyRepository.findAllPropertyCodes()).thenReturn(List.of(
                new PropertyCodeRow("old-1", "Farmhouse 1330 (5BHK)", "farmhouse-1330-5bhk-gurugram")));

        BadRequestException error = assertThrows(BadRequestException.class,
                () -> propertyService.create(request("Farmhouse 1330")));

        assertEquals("Property code Farmhouse 1330 is already in use. Please use a different code.",
                error.getMessage());
        verify(propertyRepository, never()).save(any(Property.class));
    }

    @Test
    void createWithCodeTakenOnlyInSlugIsRejected() {
        when(propertyRepository.findAllPropertyCodes()).thenReturn(List.of(
                new PropertyCodeRow("old-1", "Luxury Farm", "farmhouse-1335-4bhk-gurugram")));

        assertThrows(BadRequestException.class,
                () -> propertyService.create(request("Farmhouse 1335 (4BHK)")));
        verify(propertyRepository, never()).save(any(Property.class));
    }

    @Test
    void createWithNextFreeCodeSaves() {
        when(propertyRepository.findAllPropertyCodes()).thenReturn(List.of(
                new PropertyCodeRow("old-1", "Farmhouse 1343 (2BHK)", "farmhouse-1343-2bhk-faridabad")));
        when(propertyRepository.save(any(Property.class))).thenAnswer(inv -> inv.getArgument(0));

        var created = propertyService.create(request("Farmhouse 1344"));

        assertEquals("Farmhouse 1344", created.title());
        verify(propertyRepository).lockPropertyCodeSeries("bookfarmvilla:property-code:FARMHOUSE");
    }

    @Test
    void editKeepingOwnCodeIsAllowedEvenIfLegacyDuplicateExists() {
        Property own = property("own-1", "Farmhouse 1330 (5BHK)", "farmhouse-1330-5bhk-gurugram");
        when(propertyRepository.findById("own-1")).thenReturn(Optional.of(own));
        when(propertyRepository.save(any(Property.class))).thenAnswer(inv -> inv.getArgument(0));

        var updated = propertyService.update("own-1", request("Farmhouse 1330 (5BHK)"));

        assertEquals("Farmhouse 1330 (5BHK)", updated.title());
        verify(propertyRepository, never()).findAllPropertyCodes();
    }

    @Test
    void editRenamingOntoAnotherPropertysCodeIsRejected() {
        Property own = property("own-1", "Farmhouse 1344", "farmhouse-1344-gurugram");
        when(propertyRepository.findById("own-1")).thenReturn(Optional.of(own));
        when(propertyRepository.findAllPropertyCodes()).thenReturn(List.of(
                new PropertyCodeRow("own-1", "Farmhouse 1344", "farmhouse-1344-gurugram"),
                new PropertyCodeRow("old-1", "Farmhouse 1330 (5BHK)", "farmhouse-1330-5bhk-gurugram")));

        assertThrows(BadRequestException.class,
                () -> propertyService.update("own-1", request("Farmhouse 1330")));
        verify(propertyRepository, never()).save(any(Property.class));
    }

    @Test
    void rejectSavesReasonForSubmitterAndApproveClearsIt() {
        Property own = property("own-1", "Farmhouse 1344", "farmhouse-1344-gurugram");
        when(propertyRepository.findById("own-1")).thenReturn(Optional.of(own));
        when(propertyRepository.save(any(Property.class))).thenAnswer(inv -> inv.getArgument(0));

        propertyService.setListingStatus("own-1", ListingStatus.REJECTED, "  Photos are not clear  ");
        assertEquals(ListingStatus.REJECTED, own.getStatus());
        assertEquals("Photos are not clear", own.getRejectionReason());

        propertyService.setListingStatus("own-1", ListingStatus.ACTIVE);
        assertEquals(ListingStatus.ACTIVE, own.getStatus());
        assertNull(own.getRejectionReason());
    }

    @Test
    void editWithBlankFieldsNeverWipesSavedData() {
        // Farmhouse 1335 (28 Dec): edit form sent empty description and
        // original name and the saved values were erased.
        Property own = property("own-1", "Farmhouse 1335 (4BHK)", "farmhouse-1335-4bhk-gurugram");
        own.setOriginalPropertyName("Saved Original");
        own.setDescription("Saved description");
        own.setAddress("Saved address");
        when(propertyRepository.findById("own-1")).thenReturn(Optional.of(own));
        when(propertyRepository.save(any(Property.class))).thenAnswer(inv -> inv.getArgument(0));

        propertyService.update("own-1", new PropertyRequest(
                null, null, "Farmhouse 1335 (4BHK)", "", "",
                PropertyType.FARMHOUSE, "", "",
                null, null,
                null, null, null,
                "", ListingStatus.ACTIVE, null,
                java.util.List.of(), java.util.List.of()));

        assertEquals("Saved Original", own.getOriginalPropertyName());
        assertEquals("Saved description", own.getDescription());
        assertEquals("Saved address", own.getAddress());
        assertEquals("Gurugram", own.getCity());
        assertEquals("9999999999", own.getContactPhone());
    }

    private PropertyRequest request(String title) {
        return new PropertyRequest(
                null, null, title, "Original Name", "Description",
                PropertyType.FARMHOUSE, "Area", "Gurugram",
                null, null,
                BigDecimal.valueOf(10000), BigDecimal.valueOf(10000), 20,
                "9999999999", ListingStatus.PENDING_APPROVAL, null,
                null, null);
    }

    private Property property(String id, String title, String slug) {
        Property property = new Property();
        property.setId(id);
        property.setTitle(title);
        property.setSlug(slug);
        property.setType(PropertyType.FARMHOUSE);
        property.setCity("Gurugram");
        property.setContactPhone("9999999999");
        property.setStatus(ListingStatus.ACTIVE);
        return property;
    }
}
