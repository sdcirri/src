package it.sdc.src.controllers;

import it.sdc.src.auth.UserPrincipal;
import it.sdc.src.dto.ContactCryptoDto;
import it.sdc.src.dto.UserCryptoDto;
import it.sdc.src.dto.UserDto;
import it.sdc.src.dto.requests.accountedits.DisplayNameChangeRequest;
import it.sdc.src.dto.requests.accountedits.UsernameChangeRequest;
import it.sdc.src.service.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@Slf4j
@RestController
@RequiredArgsConstructor
@Validated
@RequestMapping("/users")
public class UserController {
    static final String PROPIC_IO_ERROR_MSG = "Couldn't process image, please try again in a few minutes";

    private final UserService userService;

    @GetMapping("/search")
    public List<UserDto> searchUsers(
            @AuthenticationPrincipal UserPrincipal userPrincipal,
            @RequestParam("q") @NotBlank @Size(min = 3, max = 255) String searchQuery,
            @RequestParam(value = "n", defaultValue = "0") @PositiveOrZero int pageNumber
    ) {
        return userService.searchUsers(searchQuery, pageNumber, userPrincipal.getUserId());
    }

    @GetMapping("/{userId}")
    public UserDto getUserInfo(@PathVariable @NotNull UUID userId) {
        return userService.getUserInfo(userId);
    }

    @GetMapping("/{userId}/propic")
    public ResponseEntity<byte[]> getUserProPic(@PathVariable @NotNull UUID userId) {
        try {
            return ResponseEntity.ok()
                    .contentType(MediaType.IMAGE_JPEG)
                    .body(userService.getProPic(userId).orElse(null));
        } catch (S3Exception e) {
            log.error("Could not get user profile picture due to S3 error", e);
            return ResponseEntity.ok()
                    .contentType(MediaType.IMAGE_JPEG)
                    .body(null);
        }
    }

    @PutMapping("/me/display_name")
    public UserDto setDisplayName(
            @AuthenticationPrincipal UserPrincipal userPrincipal,
            @Valid @RequestBody DisplayNameChangeRequest request
    ) {
        return userService.setDisplayName(userPrincipal.getUserId(), request.displayName());
    }

    @PutMapping("/me/username")
    public UserDto setUsername(
            @AuthenticationPrincipal UserPrincipal userPrincipal,
            @Valid @RequestBody UsernameChangeRequest request
    ) {
        return userService.changeUsername(userPrincipal.getUserId(), request.username());
    }

    @PutMapping("/me/propic")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setProPic(
            @AuthenticationPrincipal UserPrincipal userPrincipal,
            @RequestParam("image") MultipartFile image
    ) {
        try {
            userService.setProPic(userPrincipal.getUserId(), image.getBytes());
        } catch (IOException | S3Exception e) {
            log.error("Couldn't process image", e);
            throw new RuntimeException(PROPIC_IO_ERROR_MSG);
        }
    }

    @DeleteMapping("/me/propic")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteProPic(@AuthenticationPrincipal UserPrincipal userPrincipal) {
        try {
            userService.deleteProPic(userPrincipal.getUserId());
        } catch (S3Exception e) {
            log.error("Could not delete user profile picture due to S3 error", e);
            throw new RuntimeException(PROPIC_IO_ERROR_MSG);
        }
    }

    @GetMapping("/me/crypto")
    public UserCryptoDto getCryptoSpecs(@AuthenticationPrincipal UserPrincipal userPrincipal) {
        return userService.getMyCryptoSpecs(userPrincipal.getUserId());
    }

    @GetMapping("/{contactId}/crypto")
    public ContactCryptoDto getUserCryptoSpecs(@PathVariable @NotNull UUID contactId) {
        return userService.getUserCryptoSpecs(contactId);
    }
}
