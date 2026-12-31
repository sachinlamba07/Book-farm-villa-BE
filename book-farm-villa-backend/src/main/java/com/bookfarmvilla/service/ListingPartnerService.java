package com.bookfarmvilla.service;

import com.bookfarmvilla.dto.request.CreateListingPartnerRequest;
import com.bookfarmvilla.dto.request.ListingPartnerPropertyRequest;
import com.bookfarmvilla.dto.request.PropertyRequest;
import com.bookfarmvilla.dto.request.ResetListingPartnerPasswordRequest;
import com.bookfarmvilla.dto.response.ListingPartnerAccountResponse;
import com.bookfarmvilla.dto.response.ListingPartnerBookingHistoryResponse;
import com.bookfarmvilla.dto.response.ListingPartnerPropertyResponse;
import com.bookfarmvilla.entity.Booking;
import com.bookfarmvilla.entity.Property;
import com.bookfarmvilla.entity.PropertyImage;
import com.bookfarmvilla.entity.ReferralEarning;
import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.entity.enums.BookingStatus;
import com.bookfarmvilla.entity.enums.ListingStatus;
import com.bookfarmvilla.entity.enums.PaymentStatus;
import com.bookfarmvilla.entity.enums.PropertyType;
import com.bookfarmvilla.entity.enums.ReferralEarningSource;
import com.bookfarmvilla.entity.enums.Role;
import com.bookfarmvilla.exception.AccountLockedException;
import com.bookfarmvilla.exception.BadRequestException;
import com.bookfarmvilla.exception.DuplicateResourceException;
import com.bookfarmvilla.exception.ResourceNotFoundException;
import com.bookfarmvilla.repository.BookingRepository;
import com.bookfarmvilla.repository.PropertyRepository;
import com.bookfarmvilla.repository.ReferralEarningRepository;
import com.bookfarmvilla.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * BFV Listing Partner: admin-managed accounts (role LISTING_PARTNER in
 * the existing users table, email + password login, mobile is the
 * earning identity) plus the listing partner app's property submission,
 * own listed properties and booking history with the 1% listing earning.
 *
 * A submitted property goes to PENDING_APPROVAL (Waiting for Approval in
 * the official Admin page); approve makes it ACTIVE on website + app.
 * The owner is found/created by owner mobile (separate from the
 * submitter) so the owner can later log in with that number in Partner
 * Mode; the submitter is auto-attached as listing referrer, which is
 * the same field/mechanism admin uses to attach a listing referrer
 * (PUT /api/admin/referral/properties/{id}/listing-referrer), so the
 * existing 1% earning recording applies unchanged.
 */
@Service
public class ListingPartnerService {

    @org.springframework.beans.factory.annotation.Value("${app.cloudinary.cloud-name:}")
    private String cloudinaryCloudName;

    private final UserRepository userRepository;
    private final PropertyRepository propertyRepository;
    private final BookingRepository bookingRepository;
    private final ReferralEarningRepository referralEarningRepository;
    private final PropertyService propertyService;
    private final MobilePartnerService mobilePartnerService;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private InAppNotificationService inAppNotificationService;

    @Autowired(required = false)
    void setInAppNotificationService(InAppNotificationService inAppNotificationService) {
        this.inAppNotificationService = inAppNotificationService;
    }

    @Autowired
    public ListingPartnerService(UserRepository userRepository,
                                 PropertyRepository propertyRepository,
                                 BookingRepository bookingRepository,
                                 ReferralEarningRepository referralEarningRepository,
                                 PropertyService propertyService,
                                 MobilePartnerService mobilePartnerService,
                                 PasswordEncoder passwordEncoder) {
        this(userRepository, propertyRepository, bookingRepository, referralEarningRepository,
                propertyService, mobilePartnerService, passwordEncoder, Clock.systemUTC());
    }

    ListingPartnerService(UserRepository userRepository,
                          PropertyRepository propertyRepository,
                          BookingRepository bookingRepository,
                          ReferralEarningRepository referralEarningRepository,
                          PropertyService propertyService,
                          MobilePartnerService mobilePartnerService,
                          PasswordEncoder passwordEncoder,
                          Clock clock) {
        this.userRepository = userRepository;
        this.propertyRepository = propertyRepository;
        this.bookingRepository = bookingRepository;
        this.referralEarningRepository = referralEarningRepository;
        this.propertyService = propertyService;
        this.mobilePartnerService = mobilePartnerService;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    // ---- Admin: listing partner accounts ----

    /**
     * Public sign-up from the BFV Listing Partner app. The account is
     * created WAITING: login stays blocked until admin approves it.
     * Same validation and duplicate checks as admin creation.
     */
    @Transactional
    public ListingPartnerAccountResponse signUp(CreateListingPartnerRequest request) {
        // Both photos compulsory on sign-up; server enforces even if an
        // old app version does not send them.
        DecodedImage aadhaar = decodeImage(request.aadhaarImage(), "Aadhaar Card Front photo");
        DecodedImage aadhaarBack = decodeImage(request.aadhaarBackImage(), "Aadhaar Card Back photo");
        DecodedImage profile = decodeImage(request.profilePhoto(), "Profile photo");
        DecodedImage police = decodePdf(request.policeVerificationImage(), "Police Verification");
        return createListingPartner(request, "WAITING", aadhaar, aadhaarBack, profile, police, true);
    }

    @Transactional
    public ListingPartnerAccountResponse createAccount(CreateListingPartnerRequest request) {
        DecodedImage aadhaar = request.aadhaarImage() == null || request.aadhaarImage().isBlank()
                ? null : decodeImage(request.aadhaarImage(), "Aadhaar Card Front photo");
        DecodedImage aadhaarBack = request.aadhaarBackImage() == null
                || request.aadhaarBackImage().isBlank()
                ? null : decodeImage(request.aadhaarBackImage(), "Aadhaar Card Back photo");
        DecodedImage profile = request.profilePhoto() == null || request.profilePhoto().isBlank()
                ? null : decodeImage(request.profilePhoto(), "Profile photo");
        DecodedImage police = request.policeVerificationImage() == null
                || request.policeVerificationImage().isBlank()
                ? null : decodePdf(request.policeVerificationImage(), "Police Verification");
        return createListingPartner(request, "APPROVED", aadhaar, aadhaarBack, profile, police, false);
    }

    private ListingPartnerAccountResponse createListingPartner(
            CreateListingPartnerRequest request, String approvalStatus,
            DecodedImage aadhaar, DecodedImage aadhaarBack,
            DecodedImage profile, DecodedImage police, boolean publicSignUp) {
        String email = request.email().trim().toLowerCase();
        String mobile = MobileAuthService.normalizePhone(request.mobile());
        User existingByMobile = userRepository.findByPhone(mobile).orElse(null);
        User existingByEmail = userRepository.findByEmail(email).orElse(null);
        // Rejected applicant may apply again with the same email/mobile:
        // update that same record back to WAITING with the new details
        // and documents. Approved or waiting applicants cannot apply
        // again. A closed account stays blocked (admin closed it).
        User reapplying = null;
        if (publicSignUp) {
            if (isRejectedListingPartner(existingByMobile)
                    && (existingByEmail == null || existingByEmail == existingByMobile)) {
                reapplying = existingByMobile;
            } else if (isRejectedListingPartner(existingByEmail) && existingByMobile == null) {
                reapplying = existingByEmail;
            }
        }
        if (reapplying == null) {
            // Same mobile may already be a customer/partner (GUEST)
            // account: upgrade that same account in place so customer
            // login, bookings and partner properties keep working on
            // the same number/id.
            if (existingByMobile != null
                    && (existingByMobile.getRole() != Role.GUEST
                            || existingByMobile.isAccountClosed())) {
                throw new DuplicateResourceException(duplicateMessage(existingByMobile, "mobile"));
            }
            if (existingByEmail != null && existingByEmail != existingByMobile) {
                throw new DuplicateResourceException(duplicateMessage(existingByEmail, "email"));
            }
        }
        User user = reapplying != null ? reapplying
                : existingByMobile != null ? existingByMobile : new User();
        user.setName(request.name().trim());
        user.setEmail(email);
        user.setPhone(mobile);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(Role.LISTING_PARTNER);
        user.setAccountClosed(false);
        user.setFailedLoginAttempts(0);
        user.setListingApprovalStatus(approvalStatus);
        if (aadhaar != null) {
            user.setListingAadhaarImage(aadhaar.bytes());
            user.setListingAadhaarContentType(aadhaar.contentType());
        }
        if (aadhaarBack != null) {
            user.setListingAadhaarBackImage(aadhaarBack.bytes());
            user.setListingAadhaarBackContentType(aadhaarBack.contentType());
        }
        if (profile != null) {
            user.setListingProfilePhoto(profile.bytes());
            user.setListingProfilePhotoContentType(profile.contentType());
        }
        if (police != null) {
            user.setListingPoliceVerificationImage(police.bytes());
            user.setListingPoliceVerificationContentType(police.contentType());
        }
        return toAccountResponse(userRepository.save(user));
    }

    private static boolean isRejectedListingPartner(User user) {
        return user != null
                && user.getRole() == Role.LISTING_PARTNER
                && "REJECTED".equals(user.getListingApprovalStatus())
                && !user.isAccountClosed();
    }

    /** Clear English reason a duplicate sign-up is blocked. */
    private static String duplicateMessage(User existing, String field) {
        if (existing.isAccountClosed()) {
            return "This account is closed. Please contact BookFarmVilla support.";
        }
        if (existing.getRole() == Role.LISTING_PARTNER) {
            if ("WAITING".equals(existing.getListingApprovalStatus())) {
                return "Your application is already waiting for approval."
                        + " Please wait for the BookFarmVilla team to review it.";
            }
            if ("APPROVED".equals(existing.getListingApprovalStatus())) {
                return "This account is already approved. Please log in instead.";
            }
        }
        return "An account with this " + field + " already exists."
                + " Please log in or contact BookFarmVilla support.";
    }

    @Transactional(readOnly = true)
    public List<ListingPartnerAccountResponse> listAccounts() {
        return userRepository.findByRoleOrderByCreatedAtDesc(Role.LISTING_PARTNER).stream()
                .map(this::toAccountResponse)
                .toList();
    }

    /** Sign-ups waiting for admin approval, newest first. */
    @Transactional(readOnly = true)
    public List<ListingPartnerAccountResponse> listWaitingAccounts() {
        return userRepository.findByRoleAndListingApprovalStatusOrderByCreatedAtDesc(
                        Role.LISTING_PARTNER, "WAITING").stream()
                .map(this::toAccountResponse)
                .toList();
    }

    /** Approve a waiting sign-up: login opens. */
    @Transactional
    public ListingPartnerAccountResponse approveAccount(String id) {
        User user = findListingPartner(id);
        user.setListingApprovalStatus("APPROVED");
        user.setAccountClosed(false);
        user.setFailedLoginAttempts(0);
        User saved = userRepository.save(user);
        if (inAppNotificationService != null) {
            inAppNotificationService.notifySafely(
                    saved.getId(),
                    "ACCOUNT_APPROVED",
                    "Account approved",
                    "Your BFV Listing Partner account has been approved. You can now submit properties.",
                    "ACCOUNT",
                    saved.getId());
        }
        return toAccountResponse(saved);
    }

    /**
     * Reject a waiting sign-up: listing login stays blocked by status,
     * data retained. Account is NOT closed, so customer/partner OTP
     * login on the same mobile keeps working.
     */
    @Transactional
    public ListingPartnerAccountResponse rejectAccount(String id) {
        User user = findListingPartner(id);
        user.setListingApprovalStatus("REJECTED");
        user.setAccountClosed(false);
        User saved = userRepository.save(user);
        if (inAppNotificationService != null) {
            inAppNotificationService.notifySafely(
                    saved.getId(),
                    "ACCOUNT_REJECTED",
                    "Account not approved",
                    "Your BFV Listing Partner application was not approved. Please contact support for details.",
                    "ACCOUNT",
                    saved.getId());
        }
        return toAccountResponse(saved);
    }

    @Transactional
    public ListingPartnerAccountResponse resetPassword(String id, ResetListingPartnerPasswordRequest request) {
        User user = findListingPartner(id);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFailedLoginAttempts(0);
        return toAccountResponse(userRepository.save(user));
    }

    /** Close: account cannot log in (password or OTP) until activated; data retained. */
    @Transactional
    public ListingPartnerAccountResponse closeAccount(String id) {
        User user = findListingPartner(id);
        user.setAccountClosed(true);
        return toAccountResponse(userRepository.save(user));
    }

    @Transactional
    public ListingPartnerAccountResponse activateAccount(String id) {
        User user = findListingPartner(id);
        user.setAccountClosed(false);
        user.setListingApprovalStatus("APPROVED");
        user.setFailedLoginAttempts(0);
        return toAccountResponse(userRepository.save(user));
    }

    /** Aadhaar image bytes for the ADMIN-only endpoint; never listed. */
    @Transactional(readOnly = true)
    public DecodedImage aadhaarImage(String id) {
        User user = findListingPartner(id);
        if (user.getListingAadhaarImage() == null || user.getListingAadhaarImage().length == 0) {
            throw ResourceNotFoundException.of("Aadhaar image", id);
        }
        String type = user.getListingAadhaarContentType() == null
                ? "image/jpeg" : user.getListingAadhaarContentType();
        return new DecodedImage(user.getListingAadhaarImage(), type);
    }

    /** Aadhaar BACK bytes for the ADMIN-only endpoint; never listed. */
    @Transactional(readOnly = true)
    public DecodedImage aadhaarBackImage(String id) {
        User user = findListingPartner(id);
        if (user.getListingAadhaarBackImage() == null
                || user.getListingAadhaarBackImage().length == 0) {
            throw ResourceNotFoundException.of("Aadhaar back image", id);
        }
        String type = user.getListingAadhaarBackContentType() == null
                ? "image/jpeg" : user.getListingAadhaarBackContentType();
        return new DecodedImage(user.getListingAadhaarBackImage(), type);
    }

    /** Police Verification image bytes for the ADMIN-only endpoint. */
    @Transactional(readOnly = true)
    public DecodedImage policeVerificationImage(String id) {
        User user = findListingPartner(id);
        if (user.getListingPoliceVerificationImage() == null
                || user.getListingPoliceVerificationImage().length == 0) {
            throw ResourceNotFoundException.of("Police Verification image", id);
        }
        String type = user.getListingPoliceVerificationContentType() == null
                ? "image/jpeg" : user.getListingPoliceVerificationContentType();
        return new DecodedImage(user.getListingPoliceVerificationImage(), type);
    }

    /** Profile photo as data URI, listing partners only; else null. */
    public static String profilePhotoDataUri(User user) {
        if (user.getRole() != Role.LISTING_PARTNER
                || user.getListingProfilePhoto() == null
                || user.getListingProfilePhoto().length == 0) {
            return null;
        }
        String type = user.getListingProfilePhotoContentType() == null
                ? "image/jpeg" : user.getListingProfilePhotoContentType();
        return "data:" + type + ";base64,"
                + Base64.getEncoder().encodeToString(user.getListingProfilePhoto());
    }

    public record DecodedImage(byte[] bytes, String contentType) {
    }

    private static final int MAX_IMAGE_BYTES = 2 * 1024 * 1024;

    static DecodedImage decodeImage(String value, String label) {
        return decode(value, label, false);
    }

    /** Aadhaar / Police Verification: JPEG, PNG or PDF, max 2 MB. */
    static DecodedImage decodeDocument(String value, String label) {
        return decode(value, label, true);
    }

    /** Police Verification: PDF only. Aadhaar front/back are photos (decodeImage). */
    static DecodedImage decodePdf(String value, String label) {
        DecodedImage doc = decode(value, label, true);
        if (!"application/pdf".equals(doc.contentType())) {
            throw new BadRequestException(label + " must be a PDF file");
        }
        return doc;
    }

    /** Validate a data-URI/base64 file, max 2 MB decoded. */
    private static DecodedImage decode(String value, String label, boolean allowPdf) {
        if (value == null || value.isBlank()) {
            throw new BadRequestException(label + " is required");
        }
        String data = value.trim();
        String declaredType = null;
        if (data.startsWith("data:")) {
            int comma = data.indexOf(',');
            if (comma < 0) {
                throw new BadRequestException(label + " is not a valid file");
            }
            declaredType = data.substring(5, comma).split(";")[0].trim().toLowerCase();
            data = data.substring(comma + 1);
        }
        if (data.length() > (MAX_IMAGE_BYTES * 4 / 3) + 1024) {
            throw new BadRequestException(label + " must be under 2 MB");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(data);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException(label + " is not a valid file");
        }
        if (bytes.length == 0 || bytes.length > MAX_IMAGE_BYTES) {
            throw new BadRequestException(label + " must be under 2 MB");
        }
        String type = detectImageType(bytes);
        if (type == null && allowPdf && isPdf(bytes)) {
            type = "application/pdf";
        }
        if (type == null || (declaredType != null && !declaredType.equals(type))) {
            throw new BadRequestException(allowPdf
                    ? label + " must be a JPEG, PNG or PDF file"
                    : label + " must be a JPEG or PNG photo");
        }
        if ("application/pdf".equals(type)) {
            validatePdf(bytes, label);
            return new DecodedImage(bytes, type);
        }
        // Re-encode every image server-side: strips metadata and any
        // code hidden after the image data (polyglot files).
        return new DecodedImage(reencodeJpeg(bytes, label), "image/jpeg");
    }

    private static byte[] reencodeJpeg(byte[] bytes, String label) {
        try {
            // Size check from the header BEFORE full decode, so a tiny
            // file claiming huge pixels cannot exhaust server memory.
            try (javax.imageio.stream.ImageInputStream probe =
                    ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
                java.util.Iterator<javax.imageio.ImageReader> readers =
                        ImageIO.getImageReaders(probe);
                if (!readers.hasNext()) {
                    throw new BadRequestException(label + " is not a valid photo");
                }
                javax.imageio.ImageReader reader = readers.next();
                reader.setInput(probe);
                int w = reader.getWidth(0);
                int h = reader.getHeight(0);
                reader.dispose();
                if (w <= 0 || h <= 0 || w > 8000 || h > 8000
                        || (long) w * h > 30_000_000L) {
                    throw new BadRequestException(label + " is not a valid photo");
                }
            }
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image == null) {
                throw new BadRequestException(label + " is not a valid photo");
            }
            BufferedImage rgb = new BufferedImage(
                    image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = rgb.createGraphics();
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, rgb.getWidth(), rgb.getHeight());
            graphics.drawImage(image, 0, 0, null);
            graphics.dispose();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
            try (ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
                writer.setOutput(stream);
                ImageWriteParam param = writer.getDefaultWriteParam();
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(0.85f);
                writer.write(null, new IIOImage(rgb, null, null), param);
            } finally {
                writer.dispose();
            }
            byte[] encoded = out.toByteArray();
            if (encoded.length == 0 || encoded.length > MAX_IMAGE_BYTES) {
                throw new BadRequestException(label + " must be under 2 MB");
            }
            return encoded;
        } catch (IOException e) {
            throw new BadRequestException(label + " is not a valid photo");
        }
    }

    /** PDF: real trailer required; embedded script/actions rejected. */
    private static void validatePdf(byte[] bytes, String label) {
        String tail = new String(bytes, Math.max(0, bytes.length - 1024),
                Math.min(1024, bytes.length), StandardCharsets.ISO_8859_1);
        if (!tail.contains("%%EOF")) {
            throw new BadRequestException(label + " is not a valid PDF file");
        }
        String content = new String(bytes, StandardCharsets.ISO_8859_1);
        // Scan only the PDF structure (dictionaries), never the binary
        // stream data: compressed page/font bytes randomly contain
        // sequences like "/aa" or "/js" and normal PDFs were rejected.
        String structure = content.replaceAll("(?s)stream\\r?\\n.*?endstream", " ");
        // Un-hide obfuscated names like /Java#53cript before scanning.
        java.util.regex.Matcher hex = java.util.regex.Pattern
                .compile("#([0-9A-Fa-f]{2})").matcher(structure);
        StringBuilder normalized = new StringBuilder();
        while (hex.find()) {
            hex.appendReplacement(normalized, java.util.regex.Matcher.quoteReplacement(
                    String.valueOf((char) Integer.parseInt(hex.group(1), 16))));
        }
        hex.appendTail(normalized);
        String scan = normalized.toString().toLowerCase();
        // Token must be a whole PDF name (next char a delimiter), so
        // names like /AAPL or /JSON do not match. /AcroForm alone is a
        // normal form dictionary in government PDFs and is allowed;
        // script inside it still trips /JavaScript or /JS below.
        for (String token : new String[]{"/javascript", "/js", "/openaction", "/aa",
                "/launch", "/embeddedfile", "/richmedia", "/xfa"}) {
            if (java.util.regex.Pattern.compile(
                    java.util.regex.Pattern.quote(token) + "(?![a-z0-9])")
                    .matcher(scan).find()) {
                throw new BadRequestException(label
                        + " PDF is not allowed. Please upload the original"
                        + " Police Verification PDF without any password.");
            }
        }
    }

    private static boolean isPdf(byte[] b) {
        return b.length >= 5 && b[0] == '%' && b[1] == 'P' && b[2] == 'D'
                && b[3] == 'F' && b[4] == '-';
    }

    private static String detectImageType(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "image/png";
        }
        return null;
    }

    private User findListingPartner(String id) {
        return userRepository.findById(id)
                .filter(user -> user.getRole() == Role.LISTING_PARTNER)
                .orElseThrow(() -> ResourceNotFoundException.of("Listing partner", id));
    }

    private ListingPartnerAccountResponse toAccountResponse(User user) {
        return new ListingPartnerAccountResponse(
                user.getId(), user.getName(), user.getEmail(), user.getPhone(),
                user.getRole(), user.isAccountClosed(),
                !user.isAccountClosed() && "APPROVED".equals(user.getListingApprovalStatus()),
                user.getListingApprovalStatus(),
                "WAITING".equals(user.getListingApprovalStatus()),
                user.getListingAadhaarImage() != null && user.getListingAadhaarImage().length > 0,
                user.getListingAadhaarBackImage() != null
                        && user.getListingAadhaarBackImage().length > 0,
                user.getListingPoliceVerificationImage() != null
                        && user.getListingPoliceVerificationImage().length > 0,
                profilePhotoDataUri(user),
                user.getCreatedAt());
    }

    // ---- Listing partner app ----

    /**
     * Submit a property: PENDING_APPROVAL, public title is the next team
     * code for the type, owner found/created by owner mobile, venue
     * contact stored, submitter auto-attached as listing referrer.
     */
    @Transactional
    public ListingPartnerPropertyResponse submitProperty(String userId, ListingPartnerPropertyRequest request) {
        User submitter = requireActiveListingPartner(userId);
        UploadSecurity.validateCloudinaryImageUrls(request.imageUrls(), cloudinaryCloudName);
        String ownerMobile = MobileAuthService.normalizePhone(request.ownerMobile());
        String contactMobile = request.contactMobile() == null || request.contactMobile().isBlank()
                ? ownerMobile
                : MobileAuthService.normalizePhone(request.contactMobile());
        User owner = findOrCreateOwner(ownerMobile, request.ownerName());

        String codeTitle = mobilePartnerService.nextCodeTitle(request.type().canonical());
        var created = propertyService.create(new PropertyRequest(
                null, null, codeTitle, request.originalPropertyName().trim(), request.description(),
                request.type(), request.address(), request.city(),
                request.latitude(), request.longitude(),
                request.price(), request.price(), request.capacity(),
                contactMobile, ListingStatus.PENDING_APPROVAL, null,
                request.amenities(), request.imageUrls()));
        Property property = propertyRepository.findById(created.id())
                .orElseThrow(() -> ResourceNotFoundException.of("Property", created.id()));
        property.setOwnerUser(owner);
        property.setOwnerName(blankToNull(request.ownerName()));
        // Number bhi property par save karo, sirf owner account link par
        // nahi - link kabhi miss ho jaye to bhi number gayab nahi hoga
        // aur owner isi number se login karke property claim kar lega.
        property.setOwnerMobile(ownerMobile);
        property.setContactName(blankToNull(request.contactName()));
        property.setArea(blankToNull(request.area()));
        property.setWeekendPrice(request.weekendPrice());
        property.setMinGuests(request.minGuests());
        property.setExtraGuestPrice(request.extraGuestPrice());
        property.setBedrooms(request.bedrooms());
        property.setPricePerPlate(request.pricePerPlate() != null
                ? request.pricePerPlate()
                : request.type().canonical() == PropertyType.WEDDING_LAWN);
        property.setListingReferrerUser(submitter);
        property.setListingReferrerPhone(submitter.getPhone());
        return toPropertyResponse(propertyRepository.save(property));
    }

    @Transactional(readOnly = true)
    public List<ListingPartnerPropertyResponse> listOwnProperties(String userId) {
        requireActiveListingPartner(userId);
        return propertyRepository.findByListingReferrerUserId(userId).stream()
                .map(this::toPropertyResponse)
                .toList();
    }

    /**
     * Bookings on properties this listing partner listed, with the 1%
     * earning. Uses the recorded listing earning row when one exists;
     * otherwise computes it with the same venue-amount / availability
     * logic MobileReferralService uses when recording earnings.
     */
    @Transactional(readOnly = true)
    public List<ListingPartnerBookingHistoryResponse> bookingHistory(String userId) {
        requireActiveListingPartner(userId);
        Instant now = clock.instant();
        Map<String, ReferralEarning> earningByBookingId = referralEarningRepository
                .findByEarnerUserId(userId).stream()
                .filter(earning -> earning.getSourceType() == ReferralEarningSource.LISTING)
                .collect(Collectors.toMap(
                        earning -> earning.getBooking().getId(), earning -> earning, (a, b) -> a));
        return bookingRepository.findByPropertyListingReferrerUserId(userId).stream()
                .map(booking -> toHistoryResponse(booking, earningByBookingId.get(booking.getId()), now))
                .toList();
    }

    private ListingPartnerBookingHistoryResponse toHistoryResponse(
            Booking booking, ReferralEarning recorded, Instant now) {
        Property property = booking.getProperty();
        // 1% sirf paid / partially paid booking par. Admin unpaid ya
        // refund kar de to earning zero — History me Cancelled/Unpaid
        // dikhega, hisaab me nahi gina jayega.
        boolean cancelled = booking.getStatus() == BookingStatus.CANCELLED
                || booking.getPaymentStatus() == PaymentStatus.REFUNDED;
        boolean unpaid = booking.getPaymentStatus() == PaymentStatus.UNPAID;
        boolean noEarning = cancelled || unpaid;
        BigDecimal venueAmount;
        BigDecimal earning;
        boolean available;
        if (recorded != null) {
            venueAmount = recorded.getVenueAmount();
            earning = noEarning ? BigDecimal.ZERO : recorded.getAmount();
            available = !noEarning && recorded.isAvailableAt(now);
        } else {
            venueAmount = MobileReferralService.venueAmount(booking);
            earning = noEarning ? BigDecimal.ZERO
                    : MobileReferralService.percentOf(venueAmount, MobileReferralService.LISTING_PERCENT);
            available = !noEarning && (booking.getStatus() == BookingStatus.COMPLETED
                    || !now.isBefore(MobileReferralService.availableAt(booking)));
        }
        String propertyName = property == null ? null
                : property.getOriginalPropertyName() != null && !property.getOriginalPropertyName().isBlank()
                        ? property.getOriginalPropertyName()
                        : property.getTitle();
        return new ListingPartnerBookingHistoryResponse(
                booking.getId(),
                property != null ? property.getId() : null,
                propertyName,
                property != null ? property.getTitle() : null,
                booking.getBookingDate(),
                booking.getCheckInDate(),
                booking.getCheckOutDate(),
                venueAmount,
                earning,
                available,
                booking.getStatus(),
                booking.getPaymentStatus());
    }

    /** Role is enforced by @PreAuthorize; this also blocks a closed account's old token. */
    private User requireActiveListingPartner(String userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ResourceNotFoundException.of("User", userId));
        if (user.getRole() != Role.LISTING_PARTNER) {
            throw new BadRequestException("This account is not a listing partner account");
        }
        if (user.isAccountClosed()) {
            throw new AccountLockedException(
                    "This account is closed. Please contact BookFarmVilla support.");
        }
        if (!"APPROVED".equals(user.getListingApprovalStatus())) {
            throw new AccountLockedException(
                    "Your account is waiting for approval. Please wait for the BookFarmVilla team to approve it.");
        }
        return user;
    }

    /**
     * Owner login by mobile: reuse the existing account for that number
     * (never change its role/name), or create a placeholder GUEST account
     * the owner later claims by logging in with OTP on the same number.
     */
    private User findOrCreateOwner(String ownerMobile, String ownerName) {
        // Purana account number ko +91 / 91 format me rakhe ho sakta hai;
        // exact 10-digit miss ho jaye to duplicate placeholder ban jata
        // tha aur owner login par property uske asli account me nahi
        // dikhti thi. Teeno format check karo, naya account aakhri raasta.
        return userRepository.findFirstByPhoneInOrderByCreatedAtAsc(List.of(
                        ownerMobile, "+91" + ownerMobile, "91" + ownerMobile))
                .orElseGet(() -> {
                    User owner = new User();
                    owner.setName(ownerName == null || ownerName.isBlank()
                            ? "Property Owner" : ownerName.trim());
                    // Placeholder unique email: the users table requires one
                    // (same pattern as mobile OTP users); never mailed to.
                    owner.setEmail(ownerMobile + "@mobile.bookfarmvilla.local");
                    owner.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
                    owner.setPhone(ownerMobile);
                    owner.setRole(Role.GUEST);
                    return userRepository.save(owner);
                });
    }

    private ListingPartnerPropertyResponse toPropertyResponse(Property property) {
        List<String> imageUrls = property.getImages().stream()
                .map(PropertyImage::getUrl)
                .toList();
        User owner = property.getOwnerUser();
        return new ListingPartnerPropertyResponse(
                property.getId(),
                property.getTitle(),
                property.getOriginalPropertyName(),
                property.getDescription(),
                property.getType(),
                property.getAddress(),
                property.getArea(),
                property.getCity(),
                property.getLatitude(),
                property.getLongitude(),
                property.getStartingPrice(),
                property.getWeekendPrice(),
                property.getCapacity(),
                property.getMinGuests(),
                property.getExtraGuestPrice(),
                property.getBedrooms(),
                property.getPricePerPlate(),
                property.getStatus(),
                imageUrls.isEmpty() ? null : imageUrls.get(0),
                imageUrls,
                property.getAmenities().stream().map(amenity -> amenity.getName()).sorted().toList(),
                property.getOwnerName() != null ? property.getOwnerName()
                        : owner != null ? owner.getName() : null,
                // Form me dala number hi pehle; owner account link miss
                // ho to bhi Your Listed par number dikhega.
                property.getOwnerMobile() != null && !property.getOwnerMobile().isBlank()
                        ? property.getOwnerMobile()
                        : owner != null ? owner.getPhone() : null,
                property.getContactName(),
                property.getContactPhone(),
                property.getCreatedAt(),
                property.getStatus() == ListingStatus.REJECTED ? property.getRejectionReason() : null);
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
