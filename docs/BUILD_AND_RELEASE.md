# Build and publish v1.0.0

## Recommended: GitHub Actions

No release asset was generated in the preparation environment (SDK and Gradle unavailable). The repository includes workflows to generate the APK/AAB on your own GitHub runner. GitHub is only used for compilation, not by the installed app.

### A. Upload source

Extract the source ZIP and upload its contents with the project structure intact. On a fresh GitHub repository, use GitHub Desktop or Git CLI so hidden directories such as `.github/workflows` are retained. Do not upload the outer ZIP in place of the project files. No signing secrets or keystores belong in Git.

Run **Actions → Android CI → Run workflow**. A successful run produces a debug APK and test reports. Check the reports and test the debug APK on your device.

### B. Create and safeguard your release signing key

Do this once on your own computer. Android Studio's **Build → Generate Signed Bundle / APK** wizard can create a new keystore; alternatively with JDK 17:

```sh
keytool -genkeypair -v -keystore cgpa-release.jks -storetype JKS -alias cgpa-planner -keyalg RSA -keysize 2048 -validity 10000
```

Use strong passwords and keep the original keystore, alias and passwords offline and backed up. Do not use an unrelated app's private key without deciding your signing-key strategy. You must use the same key to update direct-install APKs under the same application ID. Google Play's App Signing may use a different app-signing key than your upload key; do not assume a Play-installed app can be updated with the GitHub APK.

### C. Configure repository secrets

Convert the keystore to one line of Base64 locally. Base64 is not encryption; handle the output like a private key.

Linux/macOS:
```sh
base64 < cgpa-release.jks | tr -d '\n'
```

Windows PowerShell:
```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes((Resolve-Path ".\cgpa-release.jks")))
```

GitHub repository → Settings → Secrets and variables → Actions → New repository secret.

| Secret | Value |
|---|---|
| RELEASE_KEYSTORE_BASE64 | Base64 of your own keystore |
| RELEASE_STORE_PASSWORD | Keystore password |
| RELEASE_KEY_ALIAS | cgpa-planner (or the alias you chose) |
| RELEASE_KEY_PASSWORD | Key password |

Do not paste these values in public issues, logs or chats. The workflow decodes the key temporarily on its GitHub-hosted build runner and deletes the file at the end of the signing step.

### D. Build signed release

In GitHub Actions, choose **Build signed release (manual)** → **Run workflow**, selecting the branch that contains the reviewed code. The workflow runs tests and lint, creates signed release APK and AAB, verifies APK signature, verifies AAB JAR signature, and checks the APK for the INTERNET permission.

Download artifact `CGPA-Planner-v1.0.0-release` after a successful run. Extract the artifact ZIP; it should contain:

- `CGPA-Planner-v1.0.0.apk` — signed release APK for GitHub/direct installation.
- `CGPA-Planner-v1.0.0.aab` — signed Android App Bundle for Play Console (not directly installable).
- `SHA256SUMS.txt` — checksums of the actual signed files.
- `RELEASE_NOTES.md` and `PRIVACY_POLICY.md`.

The workflow does **not** automatically upload any file to GitHub Releases or Google Play.

### E. Publish your GitHub release manually

1. Install and validate the signed APK on a test device. Confirm the app name, calculations, export and restore, and no network permission.
2. In your repository, open **Releases → Draft a new release**.
3. Tag: `v1.0.0`; target: the commit that produced the verified build.
4. Title: `CGPA Planner for UIU Students v1.0.0`.
5. Copy the contents of RELEASE_NOTES.md into the description; attach the signed APK, AAB (optional), SHA256SUMS.txt, and privacy policy if desired.
6. Preview, then publish. Never upload your keystore or any plaintext signing passwords.

### F. Play Console

Use the signed AAB produced with your Play upload key in your app's testing or release track. Use your own Play developer account, complete the required listings and declarations, and test on supported devices. Check the current Play target API and testing requirements before submission; they may change. If the target SDK or version must change, update the app module and CI SDK version consistently, increment versionCode, and rebuild. The application ID cannot be changed after creating the Play app unless creating a different app listing.

## Local Android Studio alternative

1. Install JDK 17, Gradle 8.9, SDK Platform 35, Build Tools 35.0.0. Set `ANDROID_HOME` (or configure `local.properties` locally).
2. At the project root generate wrapper: `gradle wrapper --gradle-version 8.9 --distribution-type bin`. Import the project and sync.
3. Run `./gradlew testDebugUnitTest lintDebug assembleDebug`.
4. From Android Studio, **Build → Generate Signed Bundle / APK**, choose **Android App Bundle** to generate a signed AAB, or **APK** for a direct-install build. Select app module, release variant, and your keystore, alias and passwords. Record output path.
5. Alternatively configure the four signing environment variables (absolute path to keystore plus store password, key alias and key password), using a private shell/session:

   ```sh
   export RELEASE_STORE_FILE="/absolute/path/cgpa-release.jks"
   # Set RELEASE_STORE_PASSWORD, RELEASE_KEY_ALIAS, RELEASE_KEY_PASSWORD privately.
   ./gradlew assembleRelease bundleRelease
   ```

   Output APK: `app/build/outputs/apk/release/app-release.apk`. Output bundle: `app/build/outputs/bundle/release/app-release.aab`. Without signing environment variables, Gradle's release variant is unsigned, unless Android Studio supplies signing separately. Never publish unsigned artifacts.
6. Verify with Android SDK apksigner and JDK jarsigner:

   ```sh
   "$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --verbose app/build/outputs/apk/release/app-release.apk
   jarsigner -verify app/build/outputs/bundle/release/app-release.aab
   "$ANDROID_HOME/build-tools/35.0.0/aapt" dump permissions app/build/outputs/apk/release/app-release.apk
   ```

7. Test and create checksums as shown in the workflow before uploading.

## Version changes

For a subsequent release, update versionCode/versionName, release asset filenames in the manual workflow, About version, README, and release notes. Keep the same applicationId and compatible signing key. If JSON schema changes, implement and test migration before bumping schemaVersion.
