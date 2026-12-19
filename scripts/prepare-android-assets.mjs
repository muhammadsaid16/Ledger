import { rm } from 'node:fs/promises';
// Native assets are packaged offline; do not bundle the downloadable APK inside itself.
await rm('dist-native/downloads', { recursive: true, force: true });
await rm('dist-native/sw.js', { force: true });
