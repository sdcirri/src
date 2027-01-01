package it.sdc.src.test.fixtures;

import software.amazon.awssdk.services.s3.model.S3Exception;

public final class S3Fixtures {

    public static final S3Exception GENERIC_S3_ERROR = (S3Exception) S3Exception.builder()
            .statusCode(503)
            .message("Service Unavailable")
            .build();

}
