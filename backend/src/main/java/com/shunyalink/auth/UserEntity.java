package com.shunyalink.auth;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "users")
public class UserEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String email;

    @Column(nullable = true)
    private String password;  // stored as BCrypt hash  // null for Google users

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 10)
    private String authProvider = "LOCAL";  // LOCAL or GOOGLE

    @Column(nullable = false)
    private boolean emailVerified = false;

    // Link-In-Bio Profile Fields
    @Column(unique = true, length = 50)
    private String username;

    @Column(length = 500)
    private String bioText;

    @Column(length = 20)
    private String themeColor = "#000000";

    @Column(length = 20)
    private String profileType = "NORMAL"; // "NORMAL" or "PROGRAMMER"

    @Column(length = 50)
    private String githubUsername;

    @Column(length = 50)
    private String leetcodeUsername;

    @Column(length = 50)
    private String codeforcesUsername;

    @Column(length = 50)
    private String codeChefHandle;

    @Column(length = 50)
    private String atCoderHandle;

    @Column(length = 500)
    private String profilePictureUrl;

    /** Email this person when one of their links is blocked. */
    @Column(nullable = false)
    private boolean securityEmails = true;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = Instant.now();
    }

    public boolean isSecurityEmails() { return securityEmails; }
    public void setSecurityEmails(boolean securityEmails) { this.securityEmails = securityEmails; }

    public Long getId() { return id; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Instant getCreatedAt() { return createdAt; }
    public String getAuthProvider() { return authProvider; }
    public void setAuthProvider(String authProvider) { this.authProvider = authProvider; }
    public boolean isEmailVerified() { return emailVerified; }
    public void setEmailVerified(boolean emailVerified) { this.emailVerified = emailVerified; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    
    public String getBioText() { return bioText; }
    public void setBioText(String bioText) { this.bioText = bioText; }
    
    public String getThemeColor() { return themeColor; }
    public void setThemeColor(String themeColor) { this.themeColor = themeColor; }

    public String getProfileType() { return profileType; }
    public void setProfileType(String profileType) { this.profileType = profileType; }

    public String getGithubUsername() { return githubUsername; }
    public void setGithubUsername(String githubUsername) { this.githubUsername = githubUsername; }

    public String getLeetcodeUsername() { return leetcodeUsername; }
    public void setLeetcodeUsername(String leetcodeUsername) { this.leetcodeUsername = leetcodeUsername; }

    public String getCodeforcesUsername() { return codeforcesUsername; }
    public void setCodeforcesUsername(String codeforcesUsername) { this.codeforcesUsername = codeforcesUsername; }

    public String getCodeChefHandle() { return codeChefHandle; }
    public void setCodeChefHandle(String codeChefHandle) { this.codeChefHandle = codeChefHandle; }

    public String getAtCoderHandle() { return atCoderHandle; }
    public void setAtCoderHandle(String atCoderHandle) { this.atCoderHandle = atCoderHandle; }

    public String getProfilePictureUrl() { return profilePictureUrl; }
    public void setProfilePictureUrl(String profilePictureUrl) { this.profilePictureUrl = profilePictureUrl; }

}
