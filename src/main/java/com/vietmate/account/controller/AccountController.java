package com.vietmate.account.controller;

import com.vietmate.account.dto.ChangePasswordForm;
import com.vietmate.account.dto.DeactivateAccountForm;
import com.vietmate.account.dto.ForgotPasswordRequest;
import com.vietmate.account.dto.OwnedTripDto;
import com.vietmate.account.dto.RegisterRequest;
import com.vietmate.account.dto.ResetPasswordRequest;
import com.vietmate.account.dto.VerifyEmailRequest;
import com.vietmate.account.entity.BudgetLevel;
import com.vietmate.account.entity.Gender;
import com.vietmate.account.entity.TravelStyle;
import com.vietmate.account.entity.User;
import com.vietmate.account.service.AccountLifecycleService;
import com.vietmate.account.service.AuthService;
import com.vietmate.account.service.impl.AuthServiceImpl;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.time.Period;
import java.util.Collections;
import java.util.List;

/**
 * Account pages and form handlers: SCR-02 – SCR-06 (UC01 – UC06). Owner: Long.
 * Sign-in itself (POST /sign-in) is handled by Spring Security
 * (common.security).
 */
@Controller
public class AccountController {

    private final AuthService authService;
    private final AccountLifecycleService accountLifecycleService;
    private com.vietmate.account.repository.UserRepository userRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setUserRepository(com.vietmate.account.repository.UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public AccountController(AuthService authService,
            AccountLifecycleService accountLifecycleService) {
        this.authService = authService;
        this.accountLifecycleService = accountLifecycleService;
    }

    @GetMapping("/sign-in")
    public String login(Model model, CsrfToken csrfToken) {
        if (csrfToken != null) {
            csrfToken.getToken();
        }
        if (!model.containsAttribute("registerRequest")) {
            model.addAttribute("registerRequest", new RegisterRequest());
        }
        addRegisterReferenceAttributes(model);
        return "account/sign-in";
    }

    @GetMapping("/register")
    public String registerPage(Model model, CsrfToken csrfToken) {
        if (csrfToken != null) {
            csrfToken.getToken();
        }
        if (!model.containsAttribute("registerRequest")) {
            model.addAttribute("registerRequest", new RegisterRequest());
        }
        addRegisterReferenceAttributes(model);
        return "account/register";
    }

    @PostMapping("/register")
    public String handleRegister(@Valid @ModelAttribute("registerRequest") RegisterRequest request,
            BindingResult bindingResult,
            Model model,
            RedirectAttributes redirectAttributes) {
        // Validate password confirmation match (MSG13)
        if (request.getPassword() != null && !request.getPassword().isEmpty()
                && request.getConfirmPassword() != null
                && !request.getPassword().equals(request.getConfirmPassword())) {
            bindingResult.rejectValue("confirmPassword", "MSG13", AuthServiceImpl.MSG13);
        }

        // Validate ngày sinh (không ở tương lai, tuổi <= 120 - quy tắc 15 / W9-3.2)
        if (request.getDateOfBirth() != null) {
            LocalDate dob = request.getDateOfBirth();
            LocalDate today = LocalDate.now();
            if (dob.isAfter(today)) {
                bindingResult.rejectValue("dateOfBirth", "error.dob.future", "Ngày sinh không được ở tương lai.");
            } else {
                int age = Period.between(dob, today).getYears();
                if (age > 120) {
                    bindingResult.rejectValue("dateOfBirth", "error.dob.too_old", "Độ tuổi tính từ ngày sinh không được vượt quá 120.");
                }
            }
        }

        if (bindingResult.hasErrors()) {
            addRegisterReferenceAttributes(model);
            return "account/register";
        }

        try {
            String normalizedEmail = request.getEmail().trim().toLowerCase();
            User savedUser = authService.register(request);
            redirectAttributes.addAttribute("email", normalizedEmail);
            if (savedUser != null && !savedUser.isVerificationEmailSent()) {
                redirectAttributes.addFlashAttribute("errorMessage", AuthServiceImpl.MSG26);
            } else {
                redirectAttributes.addFlashAttribute("infoMessage",
                        "Mã xác thực đã được gửi tới " + normalizedEmail + ".");
            }
            return "redirect:/verify-email";
        } catch (IllegalArgumentException ex) {
            String msg = ex.getMessage();
            if (msg != null && msg.contains("Email")) {
                bindingResult.rejectValue("email", "MSG10", msg);
            } else if (msg != null && msg.contains("Tên tài khoản")) {
                bindingResult.rejectValue("username", "MSG11", msg);
            } else if (msg != null && msg.contains("Mật khẩu xác nhận")) {
                bindingResult.rejectValue("confirmPassword", "MSG13", msg);
            } else if (msg != null && msg.contains("Mật khẩu")) {
                bindingResult.rejectValue("password", "MSG12", msg);
            } else if (msg != null && (msg.contains("Ngày sinh") || msg.contains("Độ tuổi"))) {
                bindingResult.rejectValue("dateOfBirth", "error.dateOfBirth", msg);
            } else if (msg != null && msg.contains("giới tính")) {
                bindingResult.rejectValue("gender", "error.gender", msg);
            } else if (msg != null && msg.contains("sở thích")) {
                bindingResult.rejectValue("interests", "error.interests", msg);
            } else if (msg != null && msg.contains("phong cách")) {
                bindingResult.rejectValue("travelStyle", "error.travelStyle", msg);
            } else if (msg != null && msg.contains("mức ngân sách")) {
                bindingResult.rejectValue("budgetLevel", "error.budgetLevel", msg);
            } else if (msg != null && (msg.contains("Ngân sách") || msg.contains("ngân sách"))) {
                bindingResult.rejectValue("budget", "error.budget", msg);
            } else {
                model.addAttribute("errorMessage", msg);
            }
            addRegisterReferenceAttributes(model);
            return "account/register";
        }
    }

    private void addRegisterReferenceAttributes(Model model) {
        model.addAttribute("genders", Gender.values());
        model.addAttribute("travelStyles", TravelStyle.values());
        model.addAttribute("budgetLevels", BudgetLevel.values());
        model.addAttribute("allInterests", List.of(
                new ProfileController.InterestOption("Biển", "Biển đảo", "🏖️"),
                new ProfileController.InterestOption("Núi", "Leo núi", "⛰️"),
                new ProfileController.InterestOption("Ẩm thực", "Ẩm thực", "🍜"),
                new ProfileController.InterestOption("Văn hóa", "Văn hóa & Lịch sử", "🏛️"),
                new ProfileController.InterestOption("Phiêu lưu", "Khám phá & Phiêu lưu", "🧗‍♂️"),
                new ProfileController.InterestOption("Chụp ảnh", "Nhiếp ảnh & Check-in", "📸"),
                new ProfileController.InterestOption("Cắm trại", "Cắm trại", "⛺"),
                new ProfileController.InterestOption("Cà phê", "Cà phê & Thư giãn", "☕"),
                new ProfileController.InterestOption("Mua sắm", "Mua sắm & Chợ đêm", "🛍️"),
                new ProfileController.InterestOption("Nghỉ dưỡng", "Nghỉ dưỡng cao cấp", "🍹")
        ));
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
            redirectAttributes.addFlashAttribute("infoMessage",
                    "Nếu email này đã đăng ký và chưa xác thực, mã xác thực mới đã được gửi tới " + cleanEmail + ".");
        } catch (IllegalArgumentException | IllegalStateException ex) {
            String msg = ex.getMessage();
            // DEF-73: do not reveal whether an email has an account or is already verified
            if (msg != null && (msg.contains("Không tìm thấy tài khoản") || msg.contains("đã được xác thực"))) {
                redirectAttributes.addAttribute("resent", "true");
                redirectAttributes.addFlashAttribute("infoMessage",
                        "Nếu email này đã đăng ký và chưa xác thực, mã xác thực mới đã được gửi tới " + cleanEmail + ".");
            } else {
                redirectAttributes.addFlashAttribute("errorMessage", msg);
            }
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
        // Kiểm tra khớp mật khẩu xác nhận (MSG13)
        if (request.getPassword() != null && !request.getPassword().isEmpty()
                && request.getConfirmPassword() != null
                && !request.getPassword().equals(request.getConfirmPassword())) {
            bindingResult.rejectValue("confirmPassword", "MSG13", AuthServiceImpl.MSG13);
        }

        if (bindingResult.hasErrors()) {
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
            HttpServletRequest httpRequest,
            Model model,
            RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            return "account/change-password";
        }

        try {
            authService.changePassword(authentication.getName(), form);
            // DEF-72: keep THIS session valid with the new password hash; all other sessions will be signed out
            if (userRepository != null && httpRequest != null) {
                var sess = httpRequest.getSession(false);
                if (sess != null) {
                    userRepository.findByEmail(authentication.getName().toLowerCase())
                            .ifPresent(u -> sess.setAttribute(
                                    com.vietmate.common.security.DeactivatedAccountFilter.SESSION_PWD_FP,
                                    u.getPasswordHash()));
                }
            }
            redirectAttributes.addFlashAttribute("successMessage", "Đã đổi mật khẩu");
            return "redirect:/account/password";
        } catch (IllegalArgumentException e) {
            String msg = e.getMessage();
            if (msg.contains("Mật khẩu hiện tại không đúng")) {
                bindingResult.rejectValue("currentPassword", "MSG25", msg);
            } else if (msg.contains("Mật khẩu mới phải khác") || msg.contains("ít nhất 8 ký tự") || msg.contains("tối đa 72")) {
                bindingResult.rejectValue("newPassword", "MSG12", msg);
            } else if (msg.contains("không khớp")) {
                bindingResult.rejectValue("confirmPassword", "MSG13", msg);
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

        return "redirect:/";
    }

    /**
     * Old addresses of the settings and ID verification pages. UC014 / UC015 are on /settings (task 2.12)
     * and UC017 on /id-verifications (task 2.4); these keep old links and bookmarks working.
     */
    @GetMapping("/account/settings/privacy")
    public String oldPrivacySettings() {
        return "redirect:/settings?tab=privacy";
    }

    @GetMapping("/account/settings/notifications")
    public String oldNotificationSettings() {
        return "redirect:/settings?tab=notifications";
    }

    @GetMapping("/account/verification")
    public String oldVerificationPage() {
        return "redirect:/id-verifications";
    }

}
