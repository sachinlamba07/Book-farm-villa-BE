package com.bookfarmvilla.config;

import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.repository.UserRepository;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MustChangePasswordFilterTest {

    @Mock
    private UserRepository userRepository;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void blocksPayoutAndOtherEndpointsWhenMustChangePasswordIsTrue() throws Exception {
        authenticate("lp-1");
        User user = new User();
        user.setId("lp-1");
        user.setMustChangePassword(true);
        when(userRepository.findById("lp-1")).thenReturn(Optional.of(user));

        MustChangePasswordFilter filter = new MustChangePasswordFilter(userRepository);
        for (String[] call : new String[][]{
                {"PUT", "/api/mobile/partner/payout-details"},
                {"POST", "/api/mobile/partner/payouts"},
                {"GET", "/api/mobile/listing-partner/properties"},
                {"GET", "/api/mobile/promo-partner/earnings"},
                {"GET", "/api/mobile/promo-partner/booking-history"},
                {"GET", "/api/mobile/notifications"}
        }) {
            MockHttpServletRequest req = new MockHttpServletRequest(call[0], call[1]);
            MockHttpServletResponse res = new MockHttpServletResponse();
            FilterChain chain = mock(FilterChain.class);

            filter.doFilter(req, res, chain);

            assertEquals(403, res.getStatus(), "Expected 403 for " + call[0] + " " + call[1]);
            assertTrue(res.getContentAsString().contains("temporary password"));
            verify(chain, never()).doFilter(req, res);
        }
    }

    @Test
    void allowsProfileAndChangePasswordAndPublicPdfWhileMustChangePasswordIsTrue() throws Exception {
        authenticate("lp-1");
        MustChangePasswordFilter filter = new MustChangePasswordFilter(userRepository);

        for (String[] call : new String[][]{
                {"GET", "/api/mobile/listing-partner/profile"},
                {"POST", "/api/mobile/listing-partner/change-password"},
                {"GET", "/api/mobile/promo-partner/profile"},
                {"POST", "/api/mobile/promo-partner/change-password"},
                {"POST", "/api/public/coupons/validate"},
                {"GET", "/api/public/listing-partner/police-verification-letter.pdf"},
                {"POST", "/api/auth/login"},
                {"POST", "/api/auth/listing-partner/forgot-password"}
        }) {
            MockHttpServletRequest req = new MockHttpServletRequest(call[0], call[1]);
            MockHttpServletResponse res = new MockHttpServletResponse();
            FilterChain chain = mock(FilterChain.class);

            filter.doFilter(req, res, chain);

            verify(chain).doFilter(req, res);
        }
    }

    @Test
    void allowsPayoutEndpointsAfterMustChangePasswordIsCleared() throws Exception {
        authenticate("lp-1");
        User user = new User();
        user.setId("lp-1");
        user.setMustChangePassword(false);
        when(userRepository.findById("lp-1")).thenReturn(Optional.of(user));

        MustChangePasswordFilter filter = new MustChangePasswordFilter(userRepository);
        MockHttpServletRequest req = new MockHttpServletRequest("PUT", "/api/mobile/partner/payout-details");
        MockHttpServletResponse res = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(req, res, chain);

        verify(chain).doFilter(req, res);
    }

    private void authenticate(String userId) {
        var auth = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_LISTING_PARTNER")));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }
}
