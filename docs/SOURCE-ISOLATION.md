# Source isolation — the QuickNovel discipline (1.9.10)

QuickNovel sources do not regress each other because one
provider is one file plus one registry line; existing
providers are never edited, regenerated, re-stamped or
overlaid. Xreader sources are declarative data read by one
engine, so the same discipline is enforced as data and
checked by the gate. Behaviour only — no QuickNovel code
(GPL) is used; Xreader stays MIT.

## The rules

1. **One source, one module.** Every inbuilt source has one
   entry in `SourceIsolation.MODULES` and one Spec in
   `BundledWave1`. The test gate fails if the lists disagree.
   A new source is: one Spec + one module line + one
   fingerprint snapshot line + contract fixtures. Nothing
   else changes.
2. **Fingerprint snapshot.** `app/src/test/resources/
   source-fingerprints.txt` pins every inbuilt definition's
   canonical hash. A builder, family-template, selector or
   road edit changes exactly the fingerprints it touches and
   the gate names them. "Good sources untouched" is checked,
   never claimed.
3. **Per-source version, not a global epoch.** Each source
   carries its own definition version (baseline 14, the last
   frozen epoch). Fixing one source bumps only its version.
4. **Pack precedence is per source.** A pack override applies
   only when its `definitionVersion` beats the inbuilt
   version for that same source. Legacy packs without a
   per-source version (Source Pack v3) keep the base-epoch
   rule. One stale override never blocks a pack's other
   sources. Uninstalling a pack returns the proven inbuilt
   definition; library books stay safe.
5. **One channel per fix.** Prove a fix in a pack on the
   phone first. Then promote the identical fingerprint into
   inbuilt (bump that source's version) and drop it from the
   pack — the pack override then retires by itself. Never
   mirror an unproven guess into both channels.
6. **Contract tests.** Popular and Latest must not be the
   same list (a fragment-only difference counts as the same
   list). One honest tab is legal; a fake second tab is not.
   Every definition needs a real host, a catalogue door and
   chapter rules. Live legs (Popular/Latest/search/details/
   chapters/text/posters, timing) are proven on the phone;
   build-side probes are evidence, never phone proof.
7. **Engine changes are their own build.** Engine, render,
   timeout or session changes ship with zero definition
   fingerprints changed, full important tests, and a
   good-source smoke recheck on the phone.
8. **Disable, don't guess.** A wall/broken source gets a
   plain state (needs Unlock / not working) with a reason,
   instead of a new candidate selector every round.

## Changing a source on purpose

Edit only that source's definition, bump only its version
in `SourceIsolation.MODULES`, update only its snapshot
line, and say in the commit which source changed and why.
If the gate names any other source, the change is not
isolated — stop and split it.
