# Contributing to Ferrous

Read the [code of conduct](CODE_OF_CONDUCT.md). Use the [issue forms](https://github.com/be-four/ferrous/issues/new/choose) for bugs and proposals. Send security reports through the process in [SECURITY.md](SECURITY.md).

## Workflow

1. Fork the repository and make a branch from `main`.
2. Keep the change focused. Describe user-visible effects and any compatibility changes in your pull request.
3. Run the relevant checks below. For a UI change, include a screenshot with private information removed. For a device issue, include the Android version, model, ABI and Ferrous version.
4. Keep credentials, signing keys, personal listening data and generated APKs out of commits. Add attribution and license notices for any new third-party assets.

## Build and test

Install JDK 17, Android SDK 35, Build Tools 35.0.0 and Python 3.12. Follow the [README build guide](README.md#build) for Android setup.

```sh
bash gradlew --no-daemon -PferrousArm64Only testDebugUnitTest assembleDebug
node --test tests/*.test.cjs
```

The Android source build and the website APK have different release histories. Identify which build you tested. Check [CHANGELOG.md](CHANGELOG.md) for user-facing releases and [docs/history.md](docs/history.md) for earlier implementation notes. Review [NOTICE.md](NOTICE.md) when changing bundled assets.
