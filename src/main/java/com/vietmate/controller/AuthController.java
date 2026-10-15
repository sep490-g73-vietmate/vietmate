package com.vietmate.controller;

import com.vietmate.dto.RegisterRequest;
import com.vietmate.dto.VerifyEmailRequest;
import com.vietmate.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/login")
    public String login(Model model) {
        return "auth/login";
    }

    @GetMapping("/")
    public String home() {
        return "redirect:/login";
    }

    @GetMapping("/register")
    public String registerPage(Model model) {
        if (!model.containsAttribute("registerRequest")) {
            model.addAttribute("registerRequest", new RegisterRequest());
        }
        return "auth/register";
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
            return "auth/register";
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
            return "auth/register";
        }
    }

    @GetMapping("/verify-email")
    public String verifyEmailPage(@RequestParam(value = "email", required = false) String email,
                                  @RequestParam(value = "code", required = false) String code,
                                  Model model) {
        model.addAttribute("email", email != null ? email.trim() : "");
        model.addAttribute("code", code != null ? code.trim() : "");
        return "auth/verify-email";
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
            return "auth/verify-email";
        }

        try {
            authService.verifyEmail(email, request.getCode());
            return "redirect:/login?verified=true";
        } catch (IllegalArgumentException ex) {
            model.addAttribute("errorMessage", ex.getMessage());
            return "auth/verify-email";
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
}
