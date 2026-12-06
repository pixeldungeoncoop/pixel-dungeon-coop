# F-Droid

`com.ceddie.pixeldungeoncoop.yml` is the draft build recipe for the F-Droid repository
([fdroiddata](https://gitlab.com/fdroid/fdroiddata)). The store texts, icon and feature graphic come from
`metadata/<locale>/` in this repository; F-Droid reads them from the tagged commit.

Per release:
1. Raise `appVersionCode` and set `appVersionName` (plain string) in `build.gradle`.
2. Add `metadata/en-US/changelogs/<versionCode>.txt` and `metadata/de/changelogs/<versionCode>.txt` (max. 500 characters).
3. Commit, tag `coop-vX.Y.Z` (the plain `vX.Y.Z` tags are Shattered Pixel Dungeon's own releases), push the tag.
   F-Droid's update check only looks at these tags (`UpdateCheckMode: Tags ^coop-v`).

First inclusion: fork fdroiddata, copy the recipe to `metadata/com.ceddie.pixeldungeoncoop.yml`,
run `fdroid lint`, `fdroid rewritemeta` and `fdroid build -v -l com.ceddie.pixeldungeoncoop`, then open a merge request
with the "App inclusion" template.

Building a release locally: see "Building" in the main `README.md`.
