# Ferrous 1.32.7 — original 1.30.1 streaming restoration
Latest UI base: exact 1.32.6 APK SHA-256 2ce761254d0b62ca28b73532bbd770a4d1ea7415e5aa9f1782eb622daba80afe.
Original streaming reference: exact 1.30.1 APK SHA-256 521547c65bb5ecd2329a77fabd4aa3202eeb8722a87eb91bcbe4b4b16976797f.
Package com.ferrous.music.v1311, versionCode 64, current signer retained.

## Restoration
- Original 1.30.1 Python app.imy and build.json copied byte-for-byte; other Chaquopy and native libraries were already identical. Local relay limit 16 and Java ticket cache 12 restored, together with matching original nine-track 20/10/5 preparation policy and previous intro/off options.
- Exact original LocalMusicRepository, WaveBuffer scheduling, PlaybackService queue/resolve/transition, listener error/retry and commands logic restored except minimum current integration safeguards: CloudStudio service/feature/maintenance hooks, Android LOCAL wake handling, user pause intent guard.
- Later aggressive/adaptive settings normalize to original auto/next behavior; removed obsolete new recovery/helper classes; current profile, member, referral, assistant, Trending artwork, icon gallery, other UI, package and signer retained. Current Downloads retains cloud control gates.
- Restoring original playback behavior also restores original retry and progression policy instead of the later auto-skip/search-specific recovery options.

## Verified
Compared both exact APKs, checked compatibility and class references, successful native DEX assembly, seven DEX checksums, ZIP integrity, 16KiB alignment, matching signer. All original Chaquopy/native assets verified byte-for-byte; current unrelated DEX and Trending helper preserved. No provider access workaround or new upstream requests implemented. Physical-device runtime and playback performance not tested; install over latest and verify.
