package com.shunyalink.auth;

import com.cloudinary.Cloudinary;
import com.cloudinary.Uploader;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A replaced picture is deleted, so "delete my account" can mean every picture they uploaded (plan PR 15). */
class CloudinaryServiceTest {

    private final Cloudinary cloudinary = mock(Cloudinary.class);
    private final Uploader uploader = mock(Uploader.class);
    private final CloudinaryService pictures = new CloudinaryService(cloudinary);

    CloudinaryServiceTest() {
        when(cloudinary.uploader()).thenReturn(uploader);
    }

    @Test
    void thePublicId_isReadFromTheAddressCloudinaryGaveUs() {
        assertThat(CloudinaryService.publicIdOf(
                "https://res.cloudinary.com/demo/image/upload/v1733480000/shunyalink/profile_pictures/abc_12-x.webp"))
                .contains("shunyalink/profile_pictures/abc_12-x");
        assertThat(CloudinaryService.publicIdOf(
                "https://res.cloudinary.com/demo/image/upload/shunyalink/profile_pictures/abc.jpg"))
                .contains("shunyalink/profile_pictures/abc");
    }

    @Test
    void nothingOutsideOurFolder_orOnAnotherHost_isEverNamedForDeletion() {
        assertThat(CloudinaryService.publicIdOf("https://res.cloudinary.com/demo/image/upload/v1/other/abc.webp")).isEmpty();
        assertThat(CloudinaryService.publicIdOf("https://evil.example/image/upload/v1/shunyalink/profile_pictures/abc.webp")).isEmpty();
        assertThat(CloudinaryService.publicIdOf("https://res.cloudinary.com/demo/image/upload/v1/shunyalink/profile_pictures/../x.webp")).isEmpty();
        assertThat(CloudinaryService.publicIdOf("https://res.cloudinary.com/demo/image/upload/v1/shunyalink/profile_pictures/a/b.webp")).isEmpty();
        assertThat(CloudinaryService.publicIdOf("not a url")).isEmpty();
        assertThat(CloudinaryService.publicIdOf(null)).isEmpty();
    }

    @Test
    void deletingAPicture_destroysItAndClearsTheCdnCopy() throws IOException {
        pictures.deleteProfilePicture("https://res.cloudinary.com/demo/image/upload/v1/shunyalink/profile_pictures/abc.webp");

        verify(uploader).destroy(eq("shunyalink/profile_pictures/abc"), eq(Map.of("invalidate", true)));
    }

    @Test
    void aPictureWeDidntUpload_isLeftAlone() throws IOException {
        pictures.deleteProfilePicture("https://img.example/elsewhere.png");

        verify(uploader, never()).destroy(any(), anyMap());
    }

    @Test
    void aFailedDelete_neverFailsTheNewPicture() throws IOException {
        when(uploader.destroy(any(), anyMap())).thenThrow(new IOException("Cloudinary is down"));

        assertThatCode(() -> pictures.deleteProfilePicture(
                "https://res.cloudinary.com/demo/image/upload/v1/shunyalink/profile_pictures/abc.webp")).doesNotThrowAnyException();
    }
}
