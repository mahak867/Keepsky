// The name, address and contact email on the early access pages, in one place: change them here and the pages, their
// titles, what a shared link shows and the list's file name all follow. The pages write them as {{name}} and {{email}}.
export const NAME = "Keepsky";
export const ADDRESS = "https://keepsky.mahakf.xyz";
export const EMAIL = "keepsky@mahakf.xyz";

/** How much cheaper the first year of Premium is for the early Premium list, in percent. A promise to everyone who joined. */
export const EARLY_OFF = 50;

/** The payment page behind "Fund it": Razorpay's own page, where the supporter picks the amount. The pages write it as {{fund}}. */
export const FUND_URL = "https://rzp.io/rzp/rZlA8QZ";

export const fill = (html: string) => html.replaceAll("{{fund}}", FUND_URL).replaceAll("{{off}}", `${EARLY_OFF}%`).replaceAll("{{name}}", NAME).replaceAll("{{email}}", EMAIL);
