"use client";

import { GoogleLogin, GoogleOAuthProvider } from "@react-oauth/google";

const CLIENT_ID = process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID || "520225938600-lci1t3a5eb08udd6qgup6qcqa6vv7cbr.apps.googleusercontent.com";

/** Google's script loads here, so only the pages with this button load it. */
export function GoogleSignIn({ text, onToken, onError }: {
  text: "signin_with" | "signup_with";
  onToken: (idToken: string) => void;
  onError: () => void;
}) {
  return (
    <GoogleOAuthProvider clientId={CLIENT_ID}>
      <GoogleLogin text={text} size="large" width="280" onError={onError}
        onSuccess={({ credential }) => (credential ? onToken(credential) : onError())} />
    </GoogleOAuthProvider>
  );
}
