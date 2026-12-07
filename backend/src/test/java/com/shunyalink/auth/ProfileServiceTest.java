package com.shunyalink.auth;

import com.shunyalink.url.UrlService;
import com.shunyalink.url.PublicBioLink;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProfileServiceTest {
    private final AuthService authService = mock(AuthService.class);
    private final UserRepository users = mock(UserRepository.class);
    private final UrlService urlService = mock(UrlService.class);
    private final CloudinaryService cloudinary = mock(CloudinaryService.class);
    private final ProfileService profiles = new ProfileService(authService, users, urlService, cloudinary);

    private static UserEntity user(long id) {
        UserEntity user = new UserEntity();
        org.springframework.test.util.ReflectionTestUtils.setField(user, "id", id); // JPA assigns IDs; no setter
        user.setUsername("madhav");
        return user;
    }

    @Test
    void aPublicProfile_neverShowsTheEmailOrVerificationStatus_andCarriesTheBioLinks() {
        ProfileResponse full = new ProfileResponse("madhav", "Madhav", "me@example.com", true, "bio", "#fff",
                "PROGRAMMER", "gh", "lc", "cf", "cc", "ac", "https://img.example/p.png", null);
        PublicBioLink link = new PublicBioLink("gh", "My GitHub", "CODE", "github.com", null);
        when(authService.getProfile("madhav")).thenReturn(full);
        when(users.findByUsername("madhav")).thenReturn(Optional.of(user(7L)));
        when(urlService.getPublicBioLinks(7L)).thenReturn(List.of(link));

        ProfileResponse publicView = profiles.publicProfile("madhav");

        assertThat(publicView.getEmail()).isNull();
        assertThat(publicView.isEmailVerified()).isFalse();
        assertThat(publicView.getName()).isEqualTo("Madhav");
        // Only what the bio page shows (PublicBioLink decides what that is; DbUrlServiceTest checks it)
        assertThat(publicView.getLinks()).containsExactly(link);
    }

    @Test
    void aNewProfilePicture_isUploaded_thenStoredOnTheUser() throws Exception {
        var file = new MockMultipartFile("file", "me.png", "image/png", new byte[] {1, 2, 3});
        UserEntity me = user(7L);
        when(cloudinary.uploadProfilePicture(file)).thenReturn("https://img.example/new.png");
        when(users.findById(7L)).thenReturn(Optional.of(me));

        assertThat(profiles.updateProfilePicture(7L, file)).isEqualTo("https://img.example/new.png");
        assertThat(me.getProfilePictureUrl()).isEqualTo("https://img.example/new.png");
        verify(users).save(me);
        verify(cloudinary, never()).deleteProfilePicture(org.mockito.ArgumentMatchers.any()); // there was none before
    }

    @Test
    void aPictureForAnAccountThatsGone_isNeverUploaded() throws Exception {
        var file = new MockMultipartFile("file", "me.png", "image/png", new byte[] {1, 2, 3});
        when(users.findById(7L)).thenReturn(Optional.empty()); // deleted between sign-in and upload

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> profiles.updateProfilePicture(7L, file))
                .isInstanceOf(com.shunyalink.exception.NotFoundException.class);
        // Otherwise the file would sit in Cloudinary with no account pointing at it, and nothing could find it to delete it.
        verify(cloudinary, never()).uploadProfilePicture(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void replacingAPicture_deletesTheOldOne_onlyAfterTheNewOneIsSaved() throws Exception {
        var file = new MockMultipartFile("file", "me.png", "image/png", new byte[] {1, 2, 3});
        UserEntity me = user(7L);
        me.setProfilePictureUrl("https://img.example/old.png");
        when(cloudinary.uploadProfilePicture(file)).thenReturn("https://img.example/new.png");
        when(users.findById(7L)).thenReturn(Optional.of(me));

        profiles.updateProfilePicture(7L, file);

        // If saving failed, the user would still point at the old picture: it must not be gone by then.
        var order = org.mockito.Mockito.inOrder(users, cloudinary);
        order.verify(users).save(me);
        order.verify(cloudinary).deleteProfilePicture("https://img.example/old.png");
        verify(cloudinary, org.mockito.Mockito.times(1)).deleteProfilePicture(org.mockito.ArgumentMatchers.any()); // and not before too
    }
}
