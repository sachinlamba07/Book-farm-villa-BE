package com.bookfarmvilla.config;

import com.bookfarmvilla.entity.User;
import com.bookfarmvilla.repository.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Spring Security SpEL helper enabling Promo Partner endpoints for both
 * standalone PROMO_PARTNER users and dual-role users (e.g. LISTING_PARTNER
 * with promoPartnerEnabled = true).
 */
@Component("promoAccess")
public class PromoPartnerAccess {

    private final UserRepository userRepository;

    public PromoPartnerAccess(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public boolean isPromoPartner(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated() || authentication.getName() == null) {
            return false;
        }
        return userRepository.findById(authentication.getName())
                .filter(user -> !user.isAccountClosed())
                .map(User::hasPromoPartnerAccess)
                .orElse(false);
    }
}
