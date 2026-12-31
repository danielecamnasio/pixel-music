# Permanent APK signing

Music keeps the existing Android application ID and uses a dedicated permanent private signing key for its installable CI APKs. CI also increments the Android version code using the workflow run number.

## One-time setup on Windows

Install [GitHub CLI](https://cli.github.com/) and a JDK (17 or later). Download this script to your computer and open PowerShell in the download folder (or use the repository copy):

```powershell
.\Configure-Signing.ps1
```

The script generates a PKCS12 keystore in the user's home folder if it does not exist, asks for a password privately, and stores the necessary values in the repository's encrypted GitHub Actions secrets. If using a previously created keystore, pass `-KeystorePath`, `-KeyAlias` and `-StoreType`. It refuses to overwrite an already configured key. Preserve the keystore and password securely; do not commit them. After setting the secrets, the script automatically starts the build on main.

## GitHub Actions secrets

If configuring manually, use Settings → Secrets and variables → Actions. Provide:

- `MUSIC_SIGNING_KEYSTORE_B64`: Base64-encoded keystore file.
- `MUSIC_SIGNING_STORE_PASSWORD`: keystore password.
- `MUSIC_SIGNING_KEY_PASSWORD`: key password (the same for most PKCS12 files).
- `MUSIC_SIGNING_KEY_ALIAS`: alias within that keystore.
- `MUSIC_SIGNING_STORE_TYPE`: PKCS12 or JKS.

Use the same key for every subsequent APK. The workflow compares the certificate embedded in the APK with the configured keystore before publishing the artifact. If secrets are missing, it publishes a separate Music Test application with ID `com.danielecamnasio.pixelmusic.debug.test`. It can be installed alongside Music, but is not an update to Music and test builds may require uninstalling the previous test copy. The main Music APK is published only with the permanent certificate.

The previously published APKs used different debug certificates. Unless the exact private key used by the currently installed APK is retained, Android cannot replace it with a new certificate. Make a backup in Music before the one-time uninstall/reinstall, then restore it after installing the permanently signed APK.
