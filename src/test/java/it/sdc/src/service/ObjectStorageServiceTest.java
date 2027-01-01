package it.sdc.src.service;

import it.sdc.src.config.S3Properties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;

import java.io.IOException;
import java.net.URI;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

public class ObjectStorageServiceTest {
    private final S3Properties properties = new S3Properties(
            URI.create("https://storage.example.com"),
            "garage",
            "src-avatars"
    );
    private S3Client s3Client;

    private ObjectStorageService objectStorageService;

    private static final S3Exception GENERIC_S3_ERROR = (S3Exception) S3Exception.builder()
            .statusCode(503)
            .message("Service Unavailable")
            .build();

    @BeforeEach
    void setUp() {
        s3Client = mock(S3Client.class);
        objectStorageService = new ObjectStorageService(properties, s3Client);
    }

    @Test
    void getPropic_existingObject_returnsBytes() {
        UUID userId = UUID.randomUUID();
        byte[] expected = {1, 2, 3};

        when(s3Client.getObjectAsBytes(any(GetObjectRequest.class))).thenReturn(
            ResponseBytes.fromByteArray(GetObjectResponse.builder().build(), expected)
        );

        Optional<byte[]> result = objectStorageService.getProPic(userId);
        assertThat(result).isNotEmpty();
        assertThat(result).contains(expected);
        verify(s3Client).getObjectAsBytes(
                argThat((GetObjectRequest request) ->
                        request.bucket().equals(properties.avatarBucket()) && request.key().equals(userId + ".jpg"))
        );
    }

    @Test
    void getPropic_nonexistentObject_returnsEmpty() {
        when(s3Client.getObjectAsBytes(any(GetObjectRequest.class)))
                .thenThrow(NoSuchKeyException.builder().build());

        Optional<byte[]> result = objectStorageService.getProPic(UUID.randomUUID());
        assertThat(result).isEmpty();
    }

    @Test
    void getPropic_propagatesS3Errors() {
        when(s3Client.getObjectAsBytes(any(GetObjectRequest.class))).thenThrow(GENERIC_S3_ERROR);

        assertThatThrownBy(() -> objectStorageService.getProPic(UUID.randomUUID()))
                .isSameAs(GENERIC_S3_ERROR);
    }

    @Test
    void putPropic_sendsCorrectBytes() throws IOException {
        UUID userId = UUID.randomUUID();
        byte[] image = {1, 2, 3};
        var captor = ArgumentCaptor.forClass(RequestBody.class);

        objectStorageService.putProPic(userId, image);

        verify(s3Client).putObject(
                argThat((PutObjectRequest request) ->
                        request.bucket().equals(properties.avatarBucket()) && request.key().equals(userId + ".jpg")),
                captor.capture()
        );

        assertThat(captor.getValue().contentStreamProvider().newStream().readAllBytes())
                .containsExactly(image);
    }

    @Test
    void putPropic_sameUserUsesSameKey() {
        UUID userId = UUID.randomUUID();
        byte[] image1 = {1, 2, 3}, image2 = {4, 5, 6};

        objectStorageService.putProPic(userId, image1);
        objectStorageService.putProPic(userId, image2);

        verify(s3Client, times(2)).putObject(
                argThat((PutObjectRequest request) -> request.key().equals(userId + ".jpg")),
                any(RequestBody.class)
        );
    }

    @Test
    void putPropic_shouldSetCorrectContentType() {
        objectStorageService.putProPic(UUID.randomUUID(), new byte[]{1, 2, 3});

        verify(s3Client).putObject(
                argThat((PutObjectRequest request) -> request.contentType().equals("image/jpeg")),
                any(RequestBody.class)
        );
    }

    @Test
    void putPropic_propagatesS3Errors() {
        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class))).thenThrow(GENERIC_S3_ERROR);

        assertThatThrownBy(() -> objectStorageService.putProPic(UUID.randomUUID(), new byte[]{1, 2, 3}))
                .isSameAs(GENERIC_S3_ERROR);
    }

    @Test
    void deletePropic_deletesObject() {
        UUID userId = UUID.randomUUID();

        objectStorageService.deleteProPic(userId);

        verify(s3Client).deleteObject(
                argThat((DeleteObjectRequest request) ->
                        request.bucket().equals(properties.avatarBucket()) && request.key().equals(userId + ".jpg"))
        );
    }

    @Test
    void deletePropic_propagatesS3Errors() {
        when(s3Client.deleteObject(any(DeleteObjectRequest.class))).thenThrow(GENERIC_S3_ERROR);

        assertThatThrownBy(() -> objectStorageService.deleteProPic(UUID.randomUUID()))
                .isSameAs(GENERIC_S3_ERROR);
    }
}
