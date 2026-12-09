# WorldTimeline

Fabric mod repository for Minecraft (`1.21.4+` client support, Java 21) with a modular client/server layout.

## Project Structure

* `src/main` – core/common logic, restoration, storage, and networking
* `src/client` – client-side UI/UX (`J` keybind) and 3D rendering
* `gradle/` & `gradlew` – Gradle Wrapper setup

## Requirements

* **Minecraft:** `1.21.4+` (client)
* **Loader:** Fabric + Fabric API
* **Java:** `21`

## Build

```bash
./gradlew build
