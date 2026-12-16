package com.portfolio.contracts.storage;

import com.portfolio.contracts.config.ContractsProperties;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

@Component
public class S3DocumentStorage implements DocumentStorage {

    private final S3Client s3;
    private final String bucket;

    public S3DocumentStorage(S3Client s3, ContractsProperties props) {
        this.s3 = s3;
        this.bucket = props.aws().s3Bucket();
    }

    @Override
    public void put(String key, byte[] content) {
        s3.putObject(PutObjectRequest.builder()
                .bucket(bucket)
                .key(key)
                .contentType("application/pdf")
                .build(), RequestBody.fromBytes(content));
    }
}
