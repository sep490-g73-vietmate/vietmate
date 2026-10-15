package com.vietmate.account.controller;

import com.vietmate.account.dto.RegisterRequest;
import com.vietmate.account.dto.VerifyEmailRequest;
import com.vietmate.account.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Account pages and form handlers: SCR-02 – SCR-06 (UC01 – UC06). Owner: Long.
 * Sign-in itself (POST /sign-in) is handled by Spring Security (common.security).
 */
@Controller
public class AccountController {

    private final AuthService authService;

    public AccountController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/sign-in")
    public String login(Model model) {
        return "account/sign-in";
    }

    @GetMapping("/register")
    public String registerPage(Model model) {
        if (!model.containsAttribute("registerRequest")) {
            model.addAttribute("registerRequest", new RegisterRequest());
        }
        return "account/register";
    }

    @PostMapping("/register")
    public String handleRegister(@Valid @ModelAttribute("registerRequest") RegisterRequest request,
                                 BindingResult bindingResult,
                                 Model model,
                                 RedirectAttributes redirectAttributes) {
        // Validate password confirmation match
        if (request.getPassword() != null && !request.getPassword().isEmpty()
                && request.getConfirmPassword() != null
                && !request.getPassword().equals(request.getConfirmPassword())) {
            bindingResult.rejectValue("confirmPassword", "error.confirmPassword", "Mật khẩu xác nhận không khớp");
        }

        if (bindingResult.hasErrors()) {
            return "account/register";
        }

        try {
            authService.register(request);
            redirectAttributes.addAttribute("email", request.getEmail());
            return "redirect:/verify-email";
        } catch (IllegalArgumentException ex) {
            String msg = ex.getMessage();
            if (msg != null && msg.contains("Email")) {
                bindingResult.rejectValue("email", "error.email", msg);
            } else if (msg != null && msg.contains("Mật khẩu xác nhận")) {
                bindingResult.rejectValue("confirmPassword", "error.confirmPassword", msg);
            } else if (msg != null && msg.contains("Mật khẩu")) {
                bindingResult.rejectValue("password", "error.password", msg);
            } else {
                model.addAttribute("errorMessage", msg);
            }
            return "account/register";
        }
    }

    @GetMapping("/verify-email")
    public String verifyEmailPage(@RequestParam(value = "email", required = false) String email,
                                  @RequestParam(value = "code", required = false) String code,
                                  Model model) {
        model.addAttribute("email", email != null ? email.trim() : "");
        model.addAttribute("code", code != null ? code.trim() : "");
        return "account/verify-email";
    }

    @PostMapping("/verify-email")
    public String handleVerifyEmail(@Valid @ModelAttribute("verifyEmailRequest") VerifyEmailRequest request,
                                    BindingResult bindingResult,
                                    Model model,
                                    RedirectAttributes redirectAttributes) {
        String email = request.getEmail() != null ? request.getEmail().trim() : "";
        model.addAttribute("email", email);

        if (bindingResult.hasErrors()) {
            String errorMsg = bindingResult.getAllErrors().get(0).getDefaultMessage();
            model.addAttribute("errorMessage", errorMsg);
            return "account/verify-email";
        }

        try {
            authService.verifyEmail(email, request.getCode());
            return "redirect:/sign-in?verified=true";
        } catch (IllegalArgumentException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
            return "account/verify-email";
        }
    }

    @PostMapping("/resend-verification")
    public String handleResendVerification(@RequestParam("email") String email,
                                           RedirectAttributes redirectAttributes) {
        String cleanEmail = email != null ? email.trim() : "";
        redirectAttributes.addAttribute("email", cleanEmail);

        try {
            authService.resendVerificationCode(cleanEmail);
            redirectAttributes.addAttribute("resent", "true");
        } catch (IllegalArgumentException | IllegalStateException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }

        return "redirect:/verify-email";
    }

    /** SCR-05 Forgot / Reset Password – UC05. TODO: add the POST handlers. */
    @GetMapping("/reset-password")
    public String resetPassword() {
        return "account/reset-password";
    }

    /** SCR-06 Change Password – UC06. TODO: add the POST handlers. */
    @GetMapping("/account/change-password")
    public String changePassword() {
        return "account/change-password";
    }
}
