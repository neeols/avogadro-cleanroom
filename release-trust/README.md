# Avogadro release keys

Verify the initial public key fingerprints with the maintainer before trusting these files.

- SSH principal: `neeols`
- SSH fingerprint: `SHA256:RwEs0csEiVrKb9VcDA79m1cKw2lUKRZhl3kJraPmXiI`
- Minisign key ID: `63A43AD61F2B36B3`
- Minisign public-key file SHA-256: `caff3b2e3a6ab5daf515477015b57ec3377d8f6f813e0dd87e0b4ca4eaba6b2e`

Use the tag, its commit ID, and the downloaded file to check a release.

```sh
git -c gpg.format=ssh -c gpg.ssh.allowedSignersFile=release-trust/allowed-signers tag -v TAG
minisign -Vm SHA256SUMS -p release-trust/minisign.pub
sha256sum --check SHA256SUMS
gh attestation verify FILE --repo neeols/avogadro-cleanroom \
  --signer-workflow neeols/avogadro-cleanroom/.github/workflows/release.yml \
  --predicate-type https://neeols.github.io/release-provenance/signed-tag/v1 \
  --format json --jq '.[].verificationResult.statement.predicate'
```

Replace `FILE` and `TAG` with the artifact filename and release tag. For every artifact, check that the attestation reports this repository, `refs/tags/TAG`, the commit returned by `git rev-parse TAG^{commit}`, and the tag object returned by `git rev-parse TAG`. GitHub records the workflow revision separately from the signed source tag when a maintainer dispatches the build.
