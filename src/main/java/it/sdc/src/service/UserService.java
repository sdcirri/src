package it.sdc.src.service;

import it.sdc.src.db.entities.UserCryptoDB;
import it.sdc.src.db.entities.UserDB;
import it.sdc.src.db.repositories.UserCryptoDBRepository;
import it.sdc.src.db.repositories.UserDBRepository;
import it.sdc.src.dto.ContactCryptoDto;
import it.sdc.src.dto.UserCryptoDto;
import it.sdc.src.dto.UserDto;
import it.sdc.src.exceptions.PartialRegistrationException;
import it.sdc.src.exceptions.UserNotFoundException;
import it.sdc.src.exceptions.UsernameAlreadyTakenException;
import it.sdc.src.service.mapping.UserCryptoMapper;
import it.sdc.src.service.mapping.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserService {
    private final UserCryptoDBRepository userCryptoRepository;
    private final UserDBRepository userRepository;

    private final UserCryptoMapper userCryptoMapper;
    private final UserMapper userMapper;

    private final ProPicNormalizer proPicNormalizer;
    private final ObjectStorageService objectStorageService;

    private UserDB requireUser(UUID userId) {
        return userRepository.findById(userId).orElseThrow(
                () -> new UserNotFoundException("User not found: ID=" + userId)
        );
    }

    private UserDB requireUserForUpdate(UUID userId) {
        return userRepository.findByIdForUpdate(userId).orElseThrow(
                () -> new UserNotFoundException("User not found: ID=" + userId)
        );
    }

    /**
     * Search for users by username
     * @param queryString prefix to match
     * @param currentPage current page index
     * @param myUserId current user ID, to exclude it from results
     * @return the list of matching users in batches of 10
     */
    public List<UserDto> searchUsers(String queryString, int currentPage, UUID myUserId) {
        return userRepository.searchByUsername(queryString.toLowerCase(), myUserId, PageRequest.of(currentPage, 10))
                .stream()
                .map(userMapper::toDto)
                .toList();
    }

    /**
     * Returns public user info
     * @param userId the user to look up
     * @return the user info
     */
    public UserDto getUserInfo(UUID userId) {
        return userMapper.toDto(requireUser(userId));
    }

    /**
     * Returns the crypto specs for the current user
     * @param userId current user ID
     * @return the user crypto specs
     * @throws UserNotFoundException on bad user ID
     */
    public UserCryptoDto getMyCryptoSpecs(UUID userId) {
        requireUser(userId);

        UserCryptoDB userCrypto = userCryptoRepository.findById(userId).orElseThrow(
                () -> new PartialRegistrationException("User has not finalized registration")
        );
        return userCryptoMapper.toPrivateDto(userCrypto);
    }

    /**
     * Returns another user's public keys for contacting them
     * @param userId user to contact
     * @return user's public keys
     */
    public ContactCryptoDto getUserCryptoSpecs(UUID userId) {
        UserCryptoDB userCrypto = userCryptoRepository.findById(userId).orElseThrow(
                () -> new UserNotFoundException("User not found")
        );
        return userCryptoMapper.toPublicDto(userCrypto);
    }

    /**
     * Change the user's display name
     * @param userId user ID
     * @param displayName the desired display name
     * @return the updated user info
     * @throws UserNotFoundException on bad user ID
     */
    @Transactional
    public UserDto setDisplayName(UUID userId, String displayName) {
        UserDB user = requireUserForUpdate(userId);
        user.setDisplayName(displayName);
        return userMapper.toDto(user);
    }

    /**
     * Change the user's unique username
     * @param userId user ID
     * @param username the desired username
     * @return the updated user info
     * @throws UserNotFoundException on bad user ID
     * @throws UsernameAlreadyTakenException when the desired username is already taken
     */
    @Transactional
    public UserDto changeUsername(UUID userId, String username) {
        UserDB user = requireUserForUpdate(userId);
        // Guarantee idempotency without stressing the DB too much
        if (user.getUsername().equals(username))
            return userMapper.toDto(user);

        user.setUsername(username);

        try {
            userRepository.flush();
        }
        catch (DataIntegrityViolationException e) {
            throw new UsernameAlreadyTakenException("Username is already taken");
        }
        return userMapper.toDto(user);
    }

    /**
     * Get a user's profile picture, if set
     * @param userId user ID
     * @return the user's profile picture bytes, if set
     * @throws S3Exception if the object storage cannot be reached
     */
    public Optional<byte[]> getProPic(UUID userId) throws S3Exception {
        requireUser(userId);
        return objectStorageService.getProPic(userId);
    }

    /**
     * Change the user's profile picture
     * @param userId user ID
     * @param rawImage image uploaded by the user
     * @throws IOException when memory IO fails inside ProPicNormalizer.normalizeImage()
     * @throws S3Exception when there was a problem saving the image
     */
    public void setProPic(UUID userId, byte[] rawImage) throws IOException, S3Exception {
        requireUser(userId);
        byte[] normalized = proPicNormalizer.normalizeImage(rawImage);
        objectStorageService.putProPic(userId, normalized);
    }

    /**
     * Deletes a user's profile picture
     * @param userId user ID
     * @throws S3Exception if the object storage cannot be reached
     */
    public void deleteProPic(UUID userId) throws S3Exception {
        requireUser(userId);
        objectStorageService.deleteProPic(userId);
    }
}
