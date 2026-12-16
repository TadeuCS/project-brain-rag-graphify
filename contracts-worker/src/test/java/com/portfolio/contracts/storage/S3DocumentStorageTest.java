package com.portfolio.contracts.storage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import static com.portfolio.contracts.TestFixtures.props;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

@DisplayName("Armazenamento S3")
class S3DocumentStorageTest {

    @Test
    @DisplayName("grava o objeto no bucket configurado como application/pdf")
    void shouldPutObject() {
        S3Client s3 = mock(S3Client.class);
        new S3DocumentStorage(s3, props()).put("contracts/CT-001.pdf", new byte[]{1});

        var captor = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3).putObject(captor.capture(), any(RequestBody.class));
        assertThat(captor.getValue().bucket()).isEqualTo("bucket");
        assertThat(captor.getValue().key()).isEqualTo("contracts/CT-001.pdf");
        assertThat(captor.getValue().contentType()).isEqualTo("application/pdf");
    }
}
