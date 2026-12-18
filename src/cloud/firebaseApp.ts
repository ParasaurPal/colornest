import { initializeApp, getApps } from "firebase/app";
import { initializeAppCheck, ReCaptchaEnterpriseProvider } from "firebase/app-check";

// Firebase is used only for Gemini AI Logic and App Check. No Auth, Firestore,
// or Firebase Storage service is initialized for the ColorNest library.
const config = {
  apiKey: import.meta.env.VITE_FIREBASE_API_KEY,
  projectId: import.meta.env.VITE_FIREBASE_PROJECT_ID,
  appId: import.meta.env.VITE_FIREBASE_APP_ID
};

export const firebaseConfigured = Boolean(config.apiKey && config.projectId && config.appId);
export const firebaseApp = firebaseConfigured
  ? getApps().find(existing => existing.options.projectId === config.projectId) || initializeApp(config)
  : null;

const recaptchaEnterpriseSiteKey = import.meta.env.VITE_RECAPTCHA_ENTERPRISE_SITE_KEY;
export const firebaseAppCheckConfigured = Boolean(firebaseApp && recaptchaEnterpriseSiteKey);
export const firebaseAppCheck = firebaseApp && recaptchaEnterpriseSiteKey
  ? initializeAppCheck(firebaseApp, {
      provider: new ReCaptchaEnterpriseProvider(recaptchaEnterpriseSiteKey),
      isTokenAutoRefreshEnabled: true
    })
  : null;
