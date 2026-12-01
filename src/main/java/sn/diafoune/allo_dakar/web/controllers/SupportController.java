package sn.diafoune.allo_dakar.web.controllers;

import jakarta.servlet.http.HttpServletRequest;
import sn.diafoune.allo_dakar.web.dtos.support.ReplyGuestRequest;
import sn.diafoune.allo_dakar.services.sms.SmsNotificationService;
import sn.diafoune.allo_dakar.web.dtos.support.MarkGuestHandledRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import sn.diafoune.allo_dakar.commons.utils.PaginationUtils;
import sn.diafoune.allo_dakar.commons.utils.SecurityUtils;
import sn.diafoune.allo_dakar.entities.SupportMessage;
import sn.diafoune.allo_dakar.entities.User;
import sn.diafoune.allo_dakar.exceptions.ResourceNotFoundException;
import sn.diafoune.allo_dakar.exceptions.TooManyRequestsException;
import sn.diafoune.allo_dakar.repositories.SupportMessageRepository;
import sn.diafoune.allo_dakar.repositories.UserRepository;
import sn.diafoune.allo_dakar.web.dtos.common.ApiResponse;
import sn.diafoune.allo_dakar.web.dtos.common.PagedResponse;
import sn.diafoune.allo_dakar.web.dtos.support.CreatePublicSupportMessageRequest;
import sn.diafoune.allo_dakar.web.dtos.support.CreateSupportMessageRequest;
import sn.diafoune.allo_dakar.web.dtos.support.SupportMessageResponse;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api/v1/support")
@RequiredArgsConstructor
public class SupportController {
    /** Anti-spam de l'endpoint public : 5 messages maximum par IP sur 10 minutes. */
    private static final int PUBLIC_MAX_MESSAGES = 5;
    private static final Duration PUBLIC_WINDOW = Duration.ofMinutes(10);

    private final SupportMessageRepository messages;
    private final UserRepository users;
    private final SmsNotificationService smsNotificationService;
    private final Map<String, Deque<Instant>> publicHits = new ConcurrentHashMap<>();

    /** Visiteur non connecté (chat flottant) : téléphone + message, sans compte. */
    @PostMapping("/public-messages")
    public ApiResponse<SupportMessageResponse> sendPublic(@Valid @RequestBody CreatePublicSupportMessageRequest request,
                                                           HttpServletRequest http) {
        checkPublicRateLimit(clientIp(http));
        SupportMessage saved = messages.save(SupportMessage.builder()
            .phoneNumber(request.phoneNumber().trim()).message(request.message().trim()).fromStaff(false).build());
        return ApiResponse.of("Message envoyé au service client", response(saved));
    }

    /** Utilisateur connecté : seul le message est requis (le numéro du profil est réutilisé s'il existe). */
    @PostMapping("/messages")
    public ApiResponse<SupportMessageResponse> send(@Valid @RequestBody CreateSupportMessageRequest request) {
        User user = users.findById(SecurityUtils.currentUserId())
            .orElseThrow(() -> ResourceNotFoundException.of("User", SecurityUtils.currentUserId()));
        String phone = blankToNull(request.phoneNumber());
        if (phone == null) phone = blankToNull(user.getPhone());
        SupportMessage saved = messages.save(SupportMessage.builder().user(user)
            .phoneNumber(phone).message(request.message().trim()).fromStaff(false).build());
        return ApiResponse.of("Message envoyé au service client", response(saved));
    }

    @GetMapping("/messages/me")
    @Transactional(readOnly = true)
    public PagedResponse<SupportMessageResponse> mine(@RequestParam(required = false) Integer page,
                                                        @RequestParam(required = false) Integer size) {
        Page<SupportMessageResponse> result = messages.findByUserIdOrderByCreatedAtAsc(
            SecurityUtils.currentUserId(), PaginationUtils.of(page, size, null, null)).map(this::response);
        return PagedResponse.of("Messages récupérés", result);
    }

    @GetMapping("/messages")
    @PreAuthorize("hasAnyRole('ADMIN', 'CUSTOMER_SERVICE')")
    @Transactional(readOnly = true)
    public PagedResponse<SupportMessageResponse> all(@RequestParam(required = false) Integer page,
                                                       @RequestParam(required = false) Integer size) {
        return PagedResponse.of("Messages de support récupérés",
            messages.findAllByOrderByCreatedAtDesc(PaginationUtils.of(page, size, null, null)).map(this::response));
    }

    @PostMapping("/messages/{userId}/reply")
    @PreAuthorize("hasAnyRole('ADMIN', 'CUSTOMER_SERVICE')")
    public ApiResponse<SupportMessageResponse> reply(@PathVariable UUID userId,
            @Valid @RequestBody CreateSupportMessageRequest request) {
        User user = users.findById(userId).orElseThrow(() -> ResourceNotFoundException.of("User", userId));
        SupportMessage saved = messages.save(SupportMessage.builder().user(user)
            .phoneNumber(blankToNull(request.phoneNumber())).message(request.message().trim()).fromStaff(true).build());
        return ApiResponse.of("Réponse envoyée", response(saved));
    }

    /** L'équipe a rappelé ce visiteur : ses messages sortent du compteur « à traiter ». */
    @PostMapping("/guests/handled")
    @PreAuthorize("hasAnyRole('ADMIN', 'CUSTOMER_SERVICE')")
    @Transactional
    public ApiResponse<Integer> markGuestHandled(@Valid @RequestBody MarkGuestHandledRequest request) {
        int updated = messages.markGuestMessagesHandled(request.phoneNumber().trim(), java.time.Instant.now());
        return ApiResponse.of("Visiteur marqué comme rappelé", updated);
    }

    /**
     * Répond par SMS à un visiteur sans compte. Le SMS part d'abord : s'il échoue, rien n'est enregistré.
     * La réponse est conservée dans le fil du visiteur et ses messages passent à « traité ».
     */
    @PostMapping("/guests/reply")
    @PreAuthorize("hasAnyRole('ADMIN', 'CUSTOMER_SERVICE')")
    @Transactional
    public ApiResponse<SupportMessageResponse> replyToGuest(@Valid @RequestBody ReplyGuestRequest request) {
        String phone = request.phoneNumber().trim();
        String text = request.message().trim();
        smsNotificationService.sendNow(phone, "Allo Dakar : " + text);
        java.time.Instant now = java.time.Instant.now();
        SupportMessage saved = messages.save(SupportMessage.builder()
            .phoneNumber(phone).message(text).fromStaff(true).handledAt(now).build());
        messages.markGuestMessagesHandled(phone, now);
        return ApiResponse.of("Réponse envoyée par SMS", response(saved));
    }

    private SupportMessageResponse response(SupportMessage m) {
        // user peut être null : message d'un visiteur non connecté.
        UUID userId = m.getUser() == null ? null : m.getUser().getId();
        return new SupportMessageResponse(m.getId(), userId, m.getPhoneNumber(),
            m.getMessage(), m.isFromStaff(), m.getCreatedAt(), m.getHandledAt() != null);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) return forwarded.split(",")[0].trim();
        return request.getRemoteAddr();
    }

    private void checkPublicRateLimit(String ip) {
        Instant now = Instant.now();
        Instant limit = now.minus(PUBLIC_WINDOW);
        Deque<Instant> hits = publicHits.computeIfAbsent(ip, k -> new ArrayDeque<>());
        synchronized (hits) {
            while (!hits.isEmpty() && hits.peekFirst().isBefore(limit)) hits.pollFirst();
            if (hits.size() >= PUBLIC_MAX_MESSAGES) {
                throw new TooManyRequestsException("Trop de messages envoyés. Réessayez dans quelques minutes.");
            }
            hits.addLast(now);
        }
        if (publicHits.size() > 10_000) {
            publicHits.entrySet().removeIf(e -> { synchronized (e.getValue()) { return e.getValue().isEmpty()
                || e.getValue().peekLast().isBefore(limit); } });
        }
    }
}
