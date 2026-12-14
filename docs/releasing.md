# Releasing Callora

The [Release workflow](https://github.com/mrwndropemoff/callora/actions/workflows/release.yml) publishes stable versions of the parent POM, core, processor and Quarkus integration under `io.github.mrwndropemoff`. A normal `./mvnw clean verify` needs no signing key or publishing token.

## One-time Central Portal setup

1. [Sign in to the Central Portal](https://central.sonatype.com/) with the GitHub account `mrwndropemoff`. Review the terms and complete any account and email verification prompts.
2. Open [View Namespaces](https://central.sonatype.com/publishing/namespaces) and confirm `io.github.mrwndropemoff` is verified. [Sonatype usually provisions this namespace on GitHub signup](https://central.sonatype.org/register/namespace/#github-namespaces). If it is missing, contact [Central Support](mailto:central-support@sonatype.com) with the username and namespace. Keep the existing Maven group.
3. On [User Tokens](https://central.sonatype.com/usertoken), generate an expiring token dedicated to Callora. Save both generated fields directly as [repository Actions secrets](https://github.com/mrwndropemoff/callora/settings/secrets/actions). The token username goes in `CENTRAL_USERNAME` and the token password in `CENTRAL_PASSWORD`. These are the two values from the token dialog. Keep them out of shell history, logs and Git. Set a renewal reminder before expiry. The [Portal API](https://central.sonatype.org/publish/publish-portal-api/) authenticates with this token.
4. Confirm the two signing secrets below exist. Run a rehearsal before the first live publication.

You can enter the two Portal values interactively in a terminal with GitHub CLI. Neither command needs a value on its command line.

```sh
gh secret set CENTRAL_USERNAME -R mrwndropemoff/callora
gh secret set CENTRAL_PASSWORD -R mrwndropemoff/callora
```

## Initial 0.1.0 publication

The [initial Central publication](https://github.com/mrwndropemoff/callora/actions/runs/49371387338) used a dispatch on **main**. The commands below document that one-time operation. For a new release, skip to [Prepare a new release](#prepare-a-new-release). Never push, move or recreate the original tag. Running the historical tag's own workflow would select the old GitHub-only release process.

```sh
gh workflow run release.yml --ref main -f tag=v0.1.0 -f mode=rehearse
# After rehearsal succeeds and the namespace and token are ready
gh workflow run release.yml --ref main -f tag=v0.1.0 -f mode=publish
```

The bootstrap validates the original annotated tag object and commit. It builds the tag, downloads the four original POMs and nine JARs from GitHub Packages, compares POMs and runtime contents with the rebuild, and signs the downloaded files unchanged. Runtime comparison ignores ZIP metadata and the build manifest. Any missing original stops the job. GitHub Packages and the GitHub Release are preserved.

## Prepare a new release

Use Bash, Python 3.10+, Git and JDK 17 or 21. Start on a clean, up-to-date main branch. Stable versions have three numeric components and must increase. Preview the exact changes and generated notes first.

```sh
git switch main
git pull --ff-only
./scripts/release.sh 0.1.1 --dry-run
./scripts/release.sh 0.1.1 --publish
```

The dry run reads local and remote Git state without editing, building, tagging or pushing. The second command updates the parent, child POMs, SCM tag, examples, README, changelog and versioned notes. It runs the library build and both consumers, commits the changes, pushes main and pushes an annotated tag. CI and the release run automatically. A failed local check leaves your edits available for inspection. Resolve the cause before committing or retrying.

For custom notes, pass `--notes /path/outside/the/repo/notes.md` to both commands. Include the new version and a non-placeholder description. Otherwise a committed `docs/releases/vX.Y.Z.md` takes precedence over the generated list of commit subjects since the previous tag. Review subjects for accuracy before publication.

To control the push yourself, omit `--publish`. That prepares a local commit. Use these commands **instead of** the automated push above.

```sh
./scripts/release.sh 0.1.1
git push origin main
git tag -a v0.1.1 -m "Callora 0.1.1"
git push origin v0.1.1
```

## Workflow and verification

1. The workflow accepts owner-triggered version tag pushes and manual dispatches on main in the upstream repository. It checks the annotated tag, main ancestry, exact versions, notes and the latest main push CI result for the same commit. CI runs the Java 17 and 21 matrix, plain Java and Quarkus clean and incremental builds, and isolated Oracle Free on Java 17. Pull requests have no publishing job.
2. For new versions the [official Sonatype Maven plugin](https://central.sonatype.org/publish/publish-portal-maven/) stages and checksums the reactor. Reproduce staging with `./mvnw -Pcentral clean verify org.sonatype.central:central-publishing-maven-plugin:0.12.0:publish`. The profile sets `skipUpload`. The unsigned ZIP is in `target/central-publishing/`. Publishing is separate from normal Maven builds.
3. A fresh runner imports the encrypted key into an ephemeral keyring. It signs and verifies each POM and JAR and bundles MD5, SHA-1, SHA-256 and SHA-512 checksums. A rehearsal builds consumers from the staged files and skips both registries and release creation.
4. In publish mode, the workflow records the attempt in GitHub Deployments before the upload. It sends the signed ZIP to the Central Portal with automatic publication enabled, saves the deployment ID and polls through validation to `PUBLISHED`. It never retries an ambiguous POST automatically.
5. Separate Java 17 and 21 runners download the release inventory from the public Maven endpoint, verify signatures and required checksums, and run both consumers. Each consumer uses a new directory, empty global and user settings, an empty local repository and a POM without GitHub Packages. The tests check resolved bytes and Maven repository origin. The runners allow up to 45 minutes for file propagation. Search and badges can update later.
6. The workflow mirrors the verified Central bytes to GitHub Packages one module at a time, confirms existing files byte for byte and creates a GitHub Release only if missing. The last job reports the outcome of each stage.

To repeat the public checks locally, use a checkout matching the consumer version. Run once with each supported JDK. GnuPG and curl are required.

```sh
work=$(mktemp -d)
python3 scripts/artifacts.py download 0.1.0 "$work"
python3 scripts/verify-consumers.py 0.1.0 . "$work"
```

## Recovery

Inspect the [workflow runs](https://github.com/mrwndropemoff/callora/actions) and [Portal deployments](https://central.sonatype.com/publishing/deployments) first. Preserve all accepted versions. To resume, use **Re-run failed jobs** while staged artifacts are available, or dispatch the same version from main.

```sh
gh workflow run release.yml --ref main -f tag=v0.1.1 -f mode=publish
gh run list --workflow release.yml --limit 3
gh run watch RUN_ID --exit-status
```

| Symptom | Recovery |
| --- | --- |
| CI or tag validation failed | Check the target commit and main push CI. Rerun failing CI for a transient error. Use a new version if the tagged source needs a change. |
| Token missing or expired | Replace both token fields. Check namespace access, then resume. |
| Upload pending or polling timed out | Dispatch again. The recorded Portal ID resumes status polling. |
| Upload response lost | Find the deployment named `callora-VERSION-SHAPREFIX` in the Portal. Supply `-f deployment_id=UUID` in the dispatch if no ID was recorded. The workflow verifies the name. If no deployment is visible, establish whether it was accepted with Central Support before marking the corresponding GitHub deployment failed. |
| Portal reports FAILED | Review validation details, fix the cause and add `-f retry_failed=true` to approve one new upload after the recorded failure. An accepted or pending deployment is never replaced by this flag. |
| Public files missing after publication | Wait for propagation and retry verification. A visible POM prevents re-upload. Use the repository endpoint to check availability independently of search. |
| GitHub Packages failed | A retry compares existing packages and uploads only entirely absent modules. A partially populated or conflicting module stops the run. Contact GitHub Support before attempting repair. |
| Release creation failed | Retry the release job or dispatch the same tag. Existing releases are kept. |

Central versions are immutable. Never change the bytes for a published version. If an artifact itself needs fixing, release a higher version.

## Signing key and recovery

The public [Callora signing key](keys/callora.asc) has fingerprint `94B4A2829F000B280B16FA1116B4D78865DDCBB9` and expires on 2029-12-13. It is distributed via the [Ubuntu keyserver](https://keyserver.ubuntu.com/pks/lookup?op=get&search=0x94B4A2829F000B280B16FA1116B4D78865DDCBB9). Confirm the fingerprint through a trusted channel.

Store the encrypted ASCII-armored private export, passphrase and revocation certificate securely. Keep an offline copy of the export and revocation certificate, with the passphrase in a separate password manager. Repository secrets cannot be read back. To restore, first test the backup in an isolated GnuPG home, verify its fingerprint and perform a test signature. Then set the repository secrets from a trusted terminal.

```sh
gh secret set CALLORA_SIGNING_KEY -R mrwndropemoff/callora < /secure/path/encrypted-private-key.asc
gh secret set CALLORA_SIGNING_PASSPHRASE -R mrwndropemoff/callora
```

Before expiry, renew the key in its dedicated keyring, back up the updated encrypted export, publish the updated public key to a [supported keyserver](https://central.sonatype.org/publish/requirements/gpg/), refresh the public key file and update the key secret. For a replacement key, update the pinned fingerprint in `scripts/artifacts.py` and this guide too. Retain historical public keys for verification. If compromised, revoke the old key, publish the revocation, rotate affected credentials and inspect the release history. Run a rehearsal before publishing again.
