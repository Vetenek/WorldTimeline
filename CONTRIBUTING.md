# Repository Rules

## Branches and Commits
- Keep main working; use feat/*, fix/*, refactor/* branches.
- Keep commits focused with clear messages.

## Files and Secrets
- Never commit build/, .gradle/, run/, compiled .jar (except wrapper), IDE files, or secrets.
- Keep Java 21, Fabric API, and 1.21.4+ client compatibility.

## Release and Modrinth
- Keep LICENSE before going public.
- Keep README.md technical and player docs/J keybind separate for Modrinth.
- Test clean build (gradlew.bat build) before release.
