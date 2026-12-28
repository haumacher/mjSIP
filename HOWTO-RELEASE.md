# How to release

## Update the documentation

* Set the version in the dependency examples of `README.md` ("Usage") to the version to be released.
* Complete the section of this version in `CHANGELOG.md`. It becomes the text of the release page, and the release fails 
  without it.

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
the section of `CHANGELOG.md`, followed by the list of merged pull requests. Follow it in the repository's Actions tab.

Do **not** run `mvn release:perform` in addition: the version would be deployed twice, and the second
deployment is rejected.

The deployment itself needs no configuration. To sign the artifacts, set these repository secrets
(Settings → Secrets and variables → Actions). Without them, the workflow reports a warning and deploys
unsigned artifacts:

| Secret            | Content                                                                |
|-------------------|------------------------------------------------------------------------|
| `GPG_PRIVATE_KEY` | ASCII-armored signing key: `gpg --armor --export-secret-keys <key-id>` |
| `GPG_PASSPHRASE`  | Passphrase of that key                                                 |

On the computer with the key, both can be set without writing the key to a file. The last command asks for the 
passphrase:

```
gpg --list-secret-keys --keyid-format long
gpg --armor --export-secret-keys <key-id> | gh secret set GPG_PRIVATE_KEY --repo haumacher/mjSIP
gh secret set GPG_PASSPHRASE --repo haumacher/mjSIP
```

To check the build, the release notes and the signing secrets without releasing, run the workflow manually (Actions →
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
