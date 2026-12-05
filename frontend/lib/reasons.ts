/** What a check found, in words for the link's owner. Codes come from the backend (PolicyV1, UrlShapeSignals); one that isn't here adds nothing for a person to read. */
const REASONS: Record<string, string> = {
  SAFE_BROWSING_MATCH: "Google lists this page as dangerous.",
  AI_FLAGGED: "The AI check thinks it's a phishing page.",
  BRAND_LOOKALIKE: "Its address imitates a well-known name.",
  BRAND_IN_SUBDOMAIN: "Its address starts with a well-known name, but belongs to someone else.",
  BRAND_IN_UNRELATED_DOMAIN: "Its address contains a well-known name.",
  MIXED_SCRIPT_HOST: "Its address mixes alphabets, which can hide a fake name.",
  PUNYCODE_HOST: "Its address uses letters that can look like others.",
  IP_LITERAL_HOST: "Its address is a number instead of a name.",
  USERINFO_IN_URL: "Its address is written to hide where it really goes.",
  DEEP_SUBDOMAINS: "Its address has unusually many parts.",
  SHORTENER_DESTINATION: "It leads to another short link.",
  SENDS_ELSEWHERE: "It sends visitors on to another site.",
  CREDENTIAL_WORDS: "Its address has words that fake login pages use.",
  SAFE_BROWSING_CLEAR: "Google doesn't list it as dangerous.",
  AI_CLEAR: "The AI check found nothing.",
  AI_UNAVAILABLE: "The AI check couldn't run.",
};

export const inWords = (codes: string[] = []) => codes.flatMap((code) => REASONS[code] ?? []);
