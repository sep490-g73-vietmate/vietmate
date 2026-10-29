package com.vietmate.account.controller;

import com.vietmate.account.dto.IdVerificationRequest;
import com.vietmate.account.dto.IdVerificationViewDto;
import com.vietmate.account.service.VerificationService;
import com.vietmate.account.dto.ChangePasswordForm;
import com.vietmate.account.dto.NotificationSettingsForm;
import com.vietmate.account.dto.PrivacySettingsForm;
import com.vietmate.account.dto.ForgotPasswordRequest;
import com.vietmate.account.dto.RegisterRequest;
import com.vietmate.account.dto.ResetPasswordRequest;
import com.vietmate.account.dto.VerifyEmailRequest;
import com.vietmate.account.service.AuthService;
import com.vietmate.account.service.UserSettingsService;
import com.vietmate.account.dto.DeactivateAccountForm;
import com.vietmate.account.dto.OwnedTripDto;
import com.vietmate.account.entity.User;
import com.vietmate.account.service.AccountLifecycleService;
import jakarta.servlet.ServletException;
import java.util.Collections;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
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
 * Sign-in itself (POST /sign-in) is handled by Spring Security
 * (common.security).
 */
@Controller
public class AccountController {

    private final AuthService authService;
    private final AccountLifecycleService accountLifecycleService;
    private final UserSettingsService userSettingsService;
    private final VerificationService verificationService;

    public AccountController(AuthService authService,
            AccountLifecycleService accountLifecycleService,
            UserSettingsService userSettingsService,
            VerificationService verificationService) {
        this.authService = authService;
        this.accountLifecycleService = accountLifecycleService;
        this.userSettingsService = userSettingsService;
        this.verificationService = verificationService;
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

    /**
     * UC005: Form yêu cầu liên kết đặt lại mật khẩu (Frame 62:269)
     */
    @GetMapping("/forgot-password")
    public String forgotPasswordPage(Model model) {
        if (!model.containsAttribute("forgotPasswordRequest")) {
            model.addAttribute("forgotPasswordRequest", new ForgotPasswordRequest());
        }
        return "account/forgot-password";
    }

    /**
     * UC005: Xử lý yêu cầu quên mật khẩu, trả về thông báo trung tính (Frame
     * 62:400)
     */
    @PostMapping("/forgot-password")
    public String handleForgotPassword(@Valid @ModelAttribute("forgotPasswordRequest") ForgotPasswordRequest request,
            BindingResult bindingResult,
            HttpServletRequest httpRequest,
            Model model) {
        if (bindingResult.hasErrors()) {
            return "account/forgot-password";
        }

        String baseUrl = httpRequest.getScheme() + "://" + httpRequest.getServerName() +
                (httpRequest.getServerPort() == 80 || httpRequest.getServerPort() == 443 ? ""
                        : ":" + httpRequest.getServerPort())
                +
                httpRequest.getContextPath();

        authService.processForgotPassword(request.getEmail(), baseUrl);

        model.addAttribute("sent", true);
        model.addAttribute("email", request.getEmail());
        return "account/forgot-password";
    }

    /**
     * UC005: Màn hình đặt lại mật khẩu mới (Frame 62:486) hoặc Báo hết hạn (Frame
     * 62:604)
     */
    @GetMapping("/reset-password")
    public String resetPasswordPage(@RequestParam(value = "token", required = false) String token,
            Model model) {
        if (token == null || token.isBlank() || !authService.isPasswordResetTokenValid(token)) {
            model.addAttribute("expired", true);
            return "account/reset-password";
        }

        model.addAttribute("expired", false);
        model.addAttribute("resetPasswordRequest", new ResetPasswordRequest(token.trim()));
        return "account/reset-password";
    }

    /**
     * UC005: Xử lý lưu mật khẩu mới
     */
    @PostMapping("/reset-password")
    public String handleResetPassword(@Valid @ModelAttribute("resetPasswordRequest") ResetPasswordRequest request,
            BindingResult bindingResult,
            Model model,
            RedirectAttributes redirectAttributes) {
        // Kiểm tra khớp mật khẩu xác nhận
        if (request.getPassword() != null && !request.getPassword().isEmpty()
                && request.getConfirmPassword() != null
                && !request.getPassword().equals(request.getConfirmPassword())) {
            bindingResult.rejectValue("confirmPassword", "error.confirmPassword", "Mật khẩu xác nhận không khớp");
        }

        if (bindingResult.hasErrors()) {
            // Kiểm tra lại tính hợp lệ của token
            if (!authService.isPasswordResetTokenValid(request.getToken())) {
                model.addAttribute("expired", true);
            } else {
                model.addAttribute("expired", false);
            }
            return "account/reset-password";
        }

        try {
            authService.resetPassword(request.getToken(), request.getPassword(), request.getConfirmPassword());
            redirectAttributes.addAttribute("reset_success", "true");
            return "redirect:/sign-in";
        } catch (IllegalArgumentException ex) {
            String msg = ex.getMessage();
            if (msg != null && msg.contains("Liên kết không còn hiệu lực")) {
                model.addAttribute("expired", true);
            } else {
                model.addAttribute("expired", false);
                model.addAttribute("errorMessage", msg);
            }
            return "account/reset-password";
        }
    }

    /**
     * Màn hình đổi mật khẩu – UC013 (Frame 62:735, 62:1025, 62:1321)
     */
    @GetMapping({ "/account/change-password", "/account/password" })
    public String showChangePasswordForm(Model model) {
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", new ChangePasswordForm());
        }
        return "account/change-password";
    }

    @PostMapping("/account/password")
    public String processChangePassword(@Valid @ModelAttribute("form") ChangePasswordForm form,
            BindingResult bindingResult,
            Authentication authentication,
            Model model,
            RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            return "account/change-password";
        }

        try {
            authService.changePassword(authentication.getName(), form);
            redirectAttributes.addFlashAttribute("successMessage", "Đã đổi mật khẩu");
            return "redirect:/account/password";
        } catch (IllegalArgumentException e) {
            String msg = e.getMessage();
            if (msg.contains("Mật khẩu hiện tại không đúng")) {
                bindingResult.rejectValue("currentPassword", "error.currentPassword", msg);
            } else if (msg.contains("Mật khẩu mới phải khác")) {
                bindingResult.rejectValue("newPassword", "error.newPassword", msg);
            } else if (msg.contains("Mật khẩu nhập lại không khớp")) {
                bindingResult.rejectValue("confirmPassword", "error.confirmPassword", msg);
            } else {
                model.addAttribute("errorMessage", msg);
            }
            return "account/change-password";
        }
    }

    /**
     * Vô hiệu hóa tài khoản – UC016 (Frame 62:3527, 62:3612, 62:3791)
     */
    @GetMapping("/account/deactivate")
    public String showDeactivatePage(Model model, Authentication authentication) {
        String email = authentication.getName();
        List<OwnedTripDto> unfinishedTrips = accountLifecycleService.getUnfinishedOwnedTrips(email);
        boolean blocked = !unfinishedTrips.isEmpty();

        model.addAttribute("blocked", blocked);
        model.addAttribute("unfinishedTrips", unfinishedTrips);
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", new DeactivateAccountForm());
        }
        return "account/deactivate";
    }

    @PostMapping("/account/deactivate")
    public String processDeactivate(@Valid @ModelAttribute("form") DeactivateAccountForm form,
            BindingResult bindingResult,
            Authentication authentication,
            HttpServletRequest request,
            Model model) {
        String email = authentication.getName();
        List<OwnedTripDto> unfinishedTrips = accountLifecycleService.getUnfinishedOwnedTrips(email);
        boolean blocked = !unfinishedTrips.isEmpty();
        model.addAttribute("blocked", blocked);
        model.addAttribute("unfinishedTrips", unfinishedTrips);

        if (bindingResult.hasErrors()) {
            model.addAttribute("showModal", true);
            return "account/deactivate";
        }

        try {
            accountLifecycleService.deactivateAccount(email, form.getPassword());
            try {
                request.logout();
            } catch (ServletException e) {
                request.getSession().invalidate();
            }
            return "redirect:/sign-in?deactivated";
        } catch (IllegalArgumentException e) {
            bindingResult.rejectValue("password", "error.password", e.getMessage());
            model.addAttribute("showModal", true);
            return "account/deactivate";
        } catch (IllegalStateException e) {
            model.addAttribute("errorMessage", e.getMessage());
            return "account/deactivate";
        }
    }

    /**
     * Kích hoạt lại tài khoản – UC003 (Frame 62:4039, 62:4093)
     */
    @GetMapping("/reactivate")
    public String showReactivatePage(Model model, Authentication authentication) {
        String email = authentication.getName();
        model.addAttribute("email", email);
        return "account/reactivate";
    }

    @PostMapping("/reactivate")
    public String processReactivate(Authentication authentication, HttpServletRequest request) {
        String email = authentication.getName();
        User user = accountLifecycleService.reactivateAccount(email);

        String activeRole = "ROLE_" + user.getRole().name();
        Authentication newAuth = new UsernamePasswordAuthenticationToken(
                authentication.getPrincipal(),
                authentication.getCredentials(),
                Collections.singletonList(new SimpleGrantedAuthority(activeRole)));
        SecurityContextHolder.getContext().setAuthentication(newAuth);

        return "redirect:/dashboard";
    }

    /**
     * Cài đặt quyền riêng tư – UC014 (Frame 62:1978)
     */
    @GetMapping("/account/settings/privacy")
    public String showPrivacySettings(Model model, Authentication authentication) {
        String email = authentication.getName();
        if (!model.containsAttribute("form")) {
            PrivacySettingsForm form = userSettingsService.getPrivacySettings(email);
            model.addAttribute("form", form);
        }
        return "account/privacy-settings";
    }

    @PostMapping("/account/settings/privacy")
    public String updatePrivacySettings(@Valid @ModelAttribute("form") PrivacySettingsForm form,
            BindingResult bindingResult,
            Authentication authentication,
            RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            return "account/privacy-settings";
        }
        String email = authentication.getName();
        userSettingsService.updatePrivacySettings(email, form);
        redirectAttributes.addFlashAttribute("successMessage", "Đã lưu cài đặt riêng tư");
        return "redirect:/account/settings/privacy";
    }

    /**
     * Cài đặt thông báo – UC015 (Frame 62:3201)
     */
    @GetMapping("/account/settings/notifications")
    public String showNotificationSettings(Model model, Authentication authentication) {
        String email = authentication.getName();
        if (!model.containsAttribute("form")) {
            NotificationSettingsForm form = userSettingsService.getNotificationSettings(email);
            model.addAttribute("form", form);
        }
        return "account/notification-settings";
    }

    @PostMapping("/account/settings/notifications")
    public String updateNotificationSettings(@ModelAttribute("form") NotificationSettingsForm form,
            BindingResult bindingResult,
            Authentication authentication,
            RedirectAttributes redirectAttributes) {
        String email = authentication.getName();
        userSettingsService.updateNotificationSettings(email, form);
        redirectAttributes.addFlashAttribute("successMessage", "Đã lưu cài đặt thông báo");
        return "redirect:/account/settings/notifications";
    }

    /**
     * Xác minh danh tính CCCD – UC017 (Frame 62:4350, 62:4825, 62:5380, 62:5870)
     */
    @GetMapping("/account/verification")
    public String showVerificationPage(Model model, Authentication authentication) {
        String email = authentication.getName();
        IdVerificationViewDto status = verificationService.getVerificationStatus(email);
        model.addAttribute("verification", status);
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", new IdVerificationRequest());
        }
        return "account/verification";
    }

    @PostMapping("/account/verification")
    public String processVerification(@ModelAttribute("form") IdVerificationRequest form,
            BindingResult bindingResult,
            Authentication authentication,
            Model model,
            RedirectAttributes redirectAttributes) {
        String email = authentication.getName();
        try {
            verificationService.submitVerification(email, form);
            redirectAttributes.addFlashAttribute("successMessage", "Đã gửi yêu cầu xác minh");
            return "redirect:/account/verification";
        } catch (IllegalArgumentException | IllegalStateException e) {
            model.addAttribute("errorMessage", e.getMessage());
            model.addAttribute("verification", verificationService.getVerificationStatus(email));
            return "account/verification";
        }
    }

}
