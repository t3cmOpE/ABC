# Ilusi Layar

Overlay video loop layar penuh berlubang piksel. Aplikasi/game di belakangnya tetap bisa dipakai dan terlihat lebih redup.

## Build
- Android Studio: buka folder ini, Run.
- Tanpa PC: push ke GitHub, workflow "Build APK" menghasilkan APK debug di tab Actions (artifact).
- CLI: `gradle assembleDebug` (Gradle 8.13, JDK 17, Android SDK 36).

## Cara pakai
1. Pilih video, atur ukuran piksel (Otomatis/Manual), celah, dan redup.
2. Tekan "Mulai ilusi", beri izin "Tampil di atas aplikasi lain".
3. Buka game. Jeda/berhenti lewat notifikasi.
