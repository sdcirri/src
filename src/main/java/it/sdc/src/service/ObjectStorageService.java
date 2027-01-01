package it.sdc.src.service;

import it.sdc.src.config.S3Properties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ObjectStorageService {
    private final S3Properties properties;
    private final S3Client s3Client;

    private static String key(UUID userId) {
        return userId + ".jpg";
    }

    /**
     * Get a user's profile picture, if set
     * @param userId the user ID
     * @return the profile picture bytes, if the user has set it
     */
    public Optional<byte[]> getProPic(UUID userId) {
        var request = GetObjectRequest.builder()
                .bucket(properties.avatarBucket())
                .key(key(userId))
                .build();
        try {
            return Optional.of(s3Client.getObjectAsBytes(request).asByteArray());
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        }
    }

    /**
     * Set or replace a user's profile picture. WARNING: profile pictures are not versioned,
     * so this operation is irreversible!
     * @param userId the user ID
     * @param propic the profile picture to set
     */
    public void putProPic(UUID userId, byte[] propic) {
        var request = PutObjectRequest.builder()
                .bucket(properties.avatarBucket())
                .key(key(userId))
                .contentType("image/jpeg")
                .build();
        s3Client.putObject(request, RequestBody.fromBytes(propic));
    }

    /**
     * Deletes a user's profile picture. WARNING: profile pictures are not versioned,
     * so this operation is irreversible!
     * @param userId the user ID
     */
    public void deleteProPic(UUID userId) {
        var request = DeleteObjectRequest.builder()
                .bucket(properties.avatarBucket())
                .key(key(userId))
                .build();
        s3Client.deleteObject(request);
    }
}
