# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Release notes

`CHANGELOG.md` contains the release notes. A change that a user of the library notices adds an entry to the topmost section, 
which is the one of the next release, in the same pull request. Write for the user: what was broken or is new, not how it is 
implemented. A change that requires action after an update gets an upgrade hint.

After a release, the first change adds the section of the next version.

## Before a release

Right before a release, and not earlier, since the version is not available before:

- Set the version in the dependency examples of `README.md` ("Usage") to the version to be released.
- Check that the topmost section of `CHANGELOG.md` has this version and is complete (`git log <last tag>..master`).

The release itself is described in `HOWTO-RELEASE.md`.
