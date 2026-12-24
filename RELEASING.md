# Releasing OpenAuto

Releases are built, signed and drafted by `.github/workflows/release.yml`. A person reads the
draft and publishes it; nothing reaches a scooter before that.

## Once: the `release` environment

In the repository's Settings > Environments, create `release` (require a reviewer; allow only
`main` and `v*` tags) with these secrets, the same names and values as OpenDash's:

| Secret | Value |
| --- | --- |
| `RELEASE_KEYSTORE_BASE64` | OpenDash's release keystore, `base64 -i release.jks` |
| `RELEASE_STORE_PASSWORD` | its store password |
| `RELEASE_KEY_ALIAS` | the key alias |
| `RELEASE_KEY_PASSWORD` | the key password |

and the variable `RELEASE_CERT_SHA256` =
`25f012a33b86ab2365b480b594998a131fa8e0edc3768c9e258440f98d4ba7ee` (OpenDash's certificate; a
secret of that name is also accepted). OpenAuto must be signed with OpenDash's key: OpenDash
grants its projection link by signature, and the catalogue checks the signer.

## Each release

1. On `main`, bump `versionCode` (by one) and `versionName` in `app/build.gradle.kts`, and merge.
2. Tag that commit and push the tag:

   ```sh
   git tag v0.1.0 && git push origin v0.1.0
   ```

   (or Actions > Release > Run workflow on `main` with the version). The run fails if the version
   is not `versionName`, the commit is not on `main`, or the APK's signer or package is wrong.
   A version with a suffix (`0.2.0-beta.1`) is drafted as a pre-release.
3. Approve the `release` environment when asked, then read the draft on the Releases page:
   `opendash-auto-<version>.apk` and `SHA256SUMS.txt`, with a link to the commits since the last published release.
4. Publish it.

OpenDash's catalogue (`catalog/catalog.json`, `openauto`) finds the APK by the asset pattern
`opendash-auto-.*\.apk` on this repository's releases, so keep the name. Riders can only download it
once the repository and its releases are public.

To build the same APK locally:

```sh
./gradlew :app:assembleGithubRelease -PopendashKeyProperties=/path/to/key.properties
```
