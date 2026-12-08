"use client";

import { GoogleLogin, GoogleOAuthProvider } from "@react-oauth/google";
import { useTheme } from "next-themes";
import { useEffect, useRef, useState } from "react";

const CLIENT_ID = process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID || "520225938600-lci1t3a5eb08udd6qgup6qcqa6vv7cbr.apps.googleusercontent.com";
const GOOGLE_MAX = 400; // Google draws its button from 200 to 400 px wide; the sign-in column is 400, so they match

/**
 * Google's button, as wide as the form above it and in the page's theme. Google draws it in a frame of a fixed size,
 * so it is measured first and drawn again when the width or the theme changes. Google's script loads only here.
 */
export function GoogleSignIn({ text, onToken, onError }: {
  text: "signin_with" | "signup_with";
  onToken: (idToken: string) => void;
  onError: () => void;
}) {
  const box = useRef<HTMLDivElement>(null);
  const [width, setWidth] = useState<number>();
  const { resolvedTheme } = useTheme();

  useEffect(() => {
    if (!box.current) return;
    const watch = new ResizeObserver(([entry]) => setWidth(Math.min(GOOGLE_MAX, Math.floor(entry.contentRect.width))));
    watch.observe(box.current);
    return () => watch.disconnect();
  }, []);

  return (
    <div ref={box} className="min-h-10 w-full">
      {width && (
        <GoogleOAuthProvider clientId={CLIENT_ID}>
          <GoogleLogin key={`${width}-${resolvedTheme}`} text={text} size="large" width={String(width)} theme={resolvedTheme === "dark" ? "filled_black" : "outline"}
            onError={onError} onSuccess={({ credential }) => (credential ? onToken(credential) : onError())} />
        </GoogleOAuthProvider>
      )}
    </div>
  );
}

/** Between the one-click way in and the form: most people who have Google pick it, so it comes first. */
export function OrWithEmail() {
  return <p className="flex items-center gap-4 text-muted-foreground before:h-px before:flex-1 before:bg-border after:h-px after:flex-1 after:bg-border">or with your email</p>;
}
