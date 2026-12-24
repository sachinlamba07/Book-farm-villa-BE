package com.bookfarmvilla.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Serves the backend-hosted Admin page shell at /admin. The page itself
 * holds no data: it logs in through the existing /api/auth/login and every
 * API it calls enforces the ADMIN role server-side.
 */
@Controller
public class AdminPageController {

    @GetMapping("/admin")
    public String admin() {
        return "forward:/admin.html";
    }
}
