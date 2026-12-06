package com.shunyalink.auth;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URI;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
public class CloudinaryService {

    private static final Logger log = LoggerFactory.getLogger(CloudinaryService.class);
    private static final long MAX_FILE_SIZE = 5 * 1024 * 1024; // 5 MB in bytes
    static final String FOLDER = "shunyalink/profile_pictures";
    /** What follows /image/upload/ in an address Cloudinary gave us: an optional version, our folder, one file name. */
    private static final Pattern OURS = Pattern.compile("(?:v\\d+/)?(" + FOLDER + "/[A-Za-z0-9_-]+)\\.[A-Za-z0-9]+");

    private final Cloudinary cloudinary;

    @Autowired
    public CloudinaryService(@Value("${CLOUDINARY_URL}") String cloudinaryUrl) {
        this(new Cloudinary(cloudinaryUrl));
        this.cloudinary.config.secure = true;
    }

    CloudinaryService(Cloudinary cloudinary) {
        this.cloudinary = cloudinary;
    }

    /**
     * Uploads a profile picture to Cloudinary with smart compression.
     * - c_fill: crops to fill the square (face-aware)
     * - w_400, h_400: shrinks to 400x400 pixels
     * - q_auto: auto-selects the best quality level
     * - f_auto: converts to WebP/AVIF for smallest size
     *
     * @param file the uploaded image file
     * @return the secure CDN URL of the uploaded image
     * @throws IOException if upload fails
     * @throws IllegalArgumentException if the file is too large or not an image
     */
    public String uploadProfilePicture(MultipartFile file) throws IOException {
        // Guard 1: Reject non-image content types
        String contentType = file.getContentType();
        if (contentType == null || !contentType.startsWith("image/")) {
            throw new IllegalArgumentException("Only image files are allowed (JPEG, PNG, WEBP).");
        }

        // Guard 2: Reject files over 5MB before streaming to Cloudinary
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("Profile picture must be smaller than 5MB.");
        }

        // Upload to Cloudinary with auto-compression transformations
        Map<?, ?> result = cloudinary.uploader().upload(file.getBytes(), ObjectUtils.asMap(
                "folder", "shunyalink/profile_pictures",
                "transformation", "c_fill,w_400,h_400,q_auto,f_auto",
                "resource_type", "image"
        ));

        return (String) result.get("secure_url");
    }

    /**
     * Deletes a picture that was replaced, and the CDN's copy of it. Best effort: the new picture is already saved, so a
     * failure here only leaves an unused file, and is logged. Only a picture in our own folder is ever named for deletion.
     */
    public void deleteProfilePicture(String url) {
        publicIdOf(url).ifPresent(publicId -> {
            try {
                cloudinary.uploader().destroy(publicId, Map.of("invalidate", true));
            } catch (IOException | RuntimeException failed) {
                log.warn("Could not delete a replaced profile picture: {}", failed.getClass().getSimpleName());
            }
        });
    }

    /** The public ID in an address Cloudinary gave us for a profile picture, or empty for any other address. */
    static Optional<String> publicIdOf(String url) {
        if (url == null) {
            return Optional.empty();
        }
        try {
            URI uri = URI.create(url);
            String path = uri.getPath();
            int start = path == null ? -1 : path.indexOf("/image/upload/");
            if (!"https".equals(uri.getScheme()) || !"res.cloudinary.com".equals(uri.getHost()) || start < 0) {
                return Optional.empty();
            }
            var match = OURS.matcher(path.substring(start + "/image/upload/".length()));
            return match.matches() ? Optional.of(match.group(1)) : Optional.empty();
        } catch (IllegalArgumentException notAnAddress) {
            return Optional.empty();
        }
    }
}
