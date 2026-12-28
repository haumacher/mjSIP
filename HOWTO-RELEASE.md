# How to release

## Set stable version number and tag version

```
mvn release:clean release:prepare
```

This sets the release version, commits, creates a tag named like the version, sets the next snapshot
version, commits again and pushes both commits and the tag.

## Release to GitHub Packages

Pushing the tag starts the GitHub workflow `.github/workflows/release.yml` ("Release to GitHub
Packages"). It checks that the tag matches the project version, builds and tests the tagged sources,
deploys the artifacts to the GitHub Packages of this repository, and creates the release page with
notes generated from the merged pull requests. Follow it in the repository's Actions tab.

Do **not** run `mvn release:perform` in addition: the version would be deployed twice, and the second
deployment is rejected.

The deployment itself needs no configuration. To sign the artifacts, set these repository secrets
(Settings → Secrets and variables → Actions). Without them, the workflow reports a warning and deploys
unsigned artifacts:

| Secret            | Content                                                                |
|-------------------|------------------------------------------------------------------------|
| `GPG_PRIVATE_KEY` | ASCII-armored signing key: `gpg --armor --export-secret-keys <key-id>` |
| `GPG_PASSPHRASE`  | Passphrase of that key                                                 |

To check the build and the signing secrets without releasing, run the workflow manually (Actions →
Release to GitHub Packages → Run workflow): it builds the selected branch but does not deploy.

A failed deployment can be repeated by re-running the workflow for the tag, as long as nothing was
published yet.

## Signing

Artifacts are GPG signed only in the `sign` profile, so a regular `mvn install` does not require a GPG
key. The key passphrase is read from the environment variable `MAVEN_GPG_PASSPHRASE` if set, otherwise
the gpg-agent is asked.

For a manual deployment (e.g. if GitHub Actions is unavailable), check out the tag and run the
following command. This needs the credentials of the server `github` in `~/.m2/settings.xml`:

```
mvn deploy -Psign
```
