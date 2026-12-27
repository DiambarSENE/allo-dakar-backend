package sn.diafoune.allo_dakar.web.controllers;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import sn.diafoune.allo_dakar.web.dtos.user.VerifyPhoneRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import sn.diafoune.allo_dakar.commons.utils.SecurityUtils;
import sn.diafoune.allo_dakar.services.interfaces.UserService;
import sn.diafoune.allo_dakar.web.dtos.common.ApiResponse;
import sn.diafoune.allo_dakar.web.dtos.user.UpdateUserRequest;
import sn.diafoune.allo_dakar.web.dtos.user.UserResponse;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final sn.diafoune.allo_dakar.services.phone.PhoneVerificationService phoneVerificationService;
    private final sn.diafoune.allo_dakar.services.interfaces.UserDeviceService userDeviceService;

    @GetMapping("/me")
    public ApiResponse<UserResponse> me() {
        return ApiResponse.of("Profil récupéré", userService.getById(SecurityUtils.currentUserId()));
    }

    /** Photo de profil (multipart « file ») : enregistrée dans la table users. */
    @PutMapping(path = "/me/photo", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<UserResponse> uploadPhoto(@org.springframework.web.bind.annotation.RequestParam("file") org.springframework.web.multipart.MultipartFile file) {
        return ApiResponse.of("Photo enregistrée", userService.uploadPhoto(SecurityUtils.currentUserId(), file));
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/me/photo")
    public ApiResponse<UserResponse> removePhoto() {
        return ApiResponse.of("Photo supprimée", userService.removePhoto(SecurityUtils.currentUserId()));
    }

    /** Photo d'un utilisateur (réservée aux utilisateurs connectés). Le paramètre v sert de version de cache. */
    @GetMapping("/{id}/photo")
    public org.springframework.http.ResponseEntity<byte[]> photo(@org.springframework.web.bind.annotation.PathVariable java.util.UUID id) {
        UserService.UserPhoto photo = userService.getPhoto(id);
        return org.springframework.http.ResponseEntity.ok()
                .contentType(org.springframework.http.MediaType.parseMediaType(photo.contentType()))
                .cacheControl(org.springframework.http.CacheControl.maxAge(java.time.Duration.ofDays(1)).cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .body(photo.bytes());
    }

    /** Envoie un code SMS (OTP) au numéro du profil. */
    @PostMapping("/me/phone/otp")
    public ApiResponse<Void> requestPhoneCode() {
        phoneVerificationService.requestCode(SecurityUtils.currentUserId());
        return ApiResponse.ok("Code envoyé par SMS");
    }

    @PostMapping("/me/phone/verify")
    public ApiResponse<UserResponse> verifyPhone(@jakarta.validation.Valid @RequestBody VerifyPhoneRequest request) {
        phoneVerificationService.verify(SecurityUtils.currentUserId(), request.code());
        return ApiResponse.of("Numéro vérifié", userService.getById(SecurityUtils.currentUserId()));
    }

    /**
     * L'application envoie à chaque démarrage connecté le modèle du téléphone, la version du système et de
     * l'application, et un identifiant d'installation aléatoire. Sert à la sécurité du compte.
     */
    @PostMapping("/me/devices")
    public ApiResponse<sn.diafoune.allo_dakar.web.dtos.user.DeviceResponse> registerDevice(
            @Valid @RequestBody sn.diafoune.allo_dakar.web.dtos.user.RegisterDeviceRequest request,
            jakarta.servlet.http.HttpServletRequest http) {
        return ApiResponse.of("Appareil enregistré",
                userDeviceService.register(SecurityUtils.currentUserId(), request, http.getRemoteAddr()));
    }

    /** Désactive mon compte (réversible par le service client). Refusé s'il reste des réservations ou trajets en cours. */
    @PostMapping("/me/deactivate")
    public ApiResponse<Void> deactivateMe() {
        userService.deactivateMe(SecurityUtils.currentUserId());
        return ApiResponse.ok("Compte désactivé");
    }

    /** Supprime mon compte et efface mes données personnelles (irréversible). Refusé s'il reste des réservations, trajets ou remboursements en cours. */
    @org.springframework.web.bind.annotation.DeleteMapping("/me")
    public ApiResponse<Void> deleteMe() {
        userService.deleteMe(SecurityUtils.currentUserId());
        return ApiResponse.ok("Compte supprimé");
    }

    @PutMapping("/me")
    public ApiResponse<UserResponse> updateMe(@Valid @RequestBody UpdateUserRequest request) {
        return ApiResponse.of("Profil mis à jour", userService.updateMe(SecurityUtils.currentUserId(), request));
    }

    @PatchMapping("/me")
    public ApiResponse<UserResponse> patchMe(@Valid @RequestBody UpdateUserRequest request) {
        return ApiResponse.of("Profil mis à jour", userService.updateMe(SecurityUtils.currentUserId(), request));
    }
}
