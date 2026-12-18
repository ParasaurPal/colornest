import type { CapacitorConfig } from '@capacitor/cli';

const config: CapacitorConfig = {
  appId: 'com.parasaurpal.colornest',
  appName: 'ColorNest',
  webDir: 'dist',
  android: {
    allowMixedContent: false
  }
};

export default config;
