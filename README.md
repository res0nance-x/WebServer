# Local Web Server
A lightweight, modern web server built in Kotlin with the Graffiti Pack Viewer interface for browsing directories and streaming media from folders or pack archives. Intended to be run locally on your LAN for viewing and playing files on other computers/devices.

## Features
- **Website Detection & Choice Screen**: Automatically detects `index.html` / `index.htm` (at root or inside a single top-level folder) and lets you choose between **View as Website** or **Directory View**, with a quick button to switch back to the website from the directory header
- **Searchable Directory Listing**: Filter files in real time with AND keywords, `"quoted phrases"`, `size<` / `size>` (`B`, `KB`, `MB`, `GB`), and `date<` / `date>` (`YYYY-MM-DD`, `today`, `yesterday`, `7d`, `24h`)
- **Direct Raw Access**: Open any file directly via its **Raw** button (or `R` in Slideshow View)
- **Slideshow & Media Playback** with optional **Auto-play** toggle:
	- **Audio Playback**: Custom seekable HTML5 audio player with play/pause, 10-second rewind/forward skip, and playback speed controls (`1x`, `1.25x`, `1.5x`, `2x`) for MP3, WAV, OGG, FLAC, M4A, AAC, and OPUS files
	- **Video Playback**: Embedded video player for MP4, WebM, OGV, MKV, AVI, and MOV formats
	- **Image Preview**: Direct display of images (PNG, JPG, JPEG, GIF, SVG, WebP, BMP, ICO)
	- **Text & HTML Previews**: Formatted text viewer and embedded HTML preview stage
- **Responsive Layout**: Touch-friendly cards and controls across mobile and desktop viewports

## Keyboard Shortcuts
### Directory View
- `/` - Focus the search/filter input
- `Esc` - Clear the active filter (or unfocus the search input)

### Slideshow View
- `Left Arrow` / `Right Arrow` - Previous / Next item
- `Space` - Toggle Auto-play slideshow
- `R` - Open the current item directly (Raw view)
- `Esc` - Return to Directory View

# Usage
- Build executable fat JAR with Gradle:
	- `./gradlew fatJar` (generates `build/libs/WebServer.jar`)
	- `./gradlew build` (runs tests and generates `build/libs/WebServer.jar` and `build/libs/WebServer-1.0-SNAPSHOT.jar`)
- Run directly via Gradle:
	- `./gradlew run`
	- `./gradlew run --args="-p 8080 /path/to/directory"`
	- `./gradlew run --args="archive.pack"`
	- `./gradlew run --args="archive.epack"`
	- `./gradlew run --args="archive.zip"`
- Run JAR directly:
	- `java -jar build/libs/WebServer-1.0-SNAPSHOT.jar [options] [target]`
- Serve specific directory:
	- `java -jar build/libs/WebServer-1.0-SNAPSHOT.jar /path/to/directory`
- Serve a pack file (.pack):
	- `java -jar build/libs/WebServer-1.0-SNAPSHOT.jar archive.pack`
- Serve an encrypted pack file (.epack):
	- `java -jar build/libs/WebServer-1.0-SNAPSHOT.jar archive.epack` (prompts for password)
	- `java -jar build/libs/WebServer-1.0-SNAPSHOT.jar --password secret archive.epack`
- Serve a ZIP file (.zip):
	- `java -jar build/libs/WebServer-1.0-SNAPSHOT.jar archive.zip`
- Serve with forgiving/loose URL matching (handles case differences, URL escapes, and path mismatches):
	- `java -jar build/libs/WebServer-1.0-SNAPSHOT.jar --loose archive.zip`
	- `./gradlew run --args="--loose archive.zip"`
- Serve on a specific port:
	- `java -jar build/libs/WebServer-1.0-SNAPSHOT.jar -p 8080 /path/to/directory`

No external dependencies for core functionality
Responsive HTML5 interface with vanilla JavaScript

For this and other projects check out https://www.res0nance.cc/index.html
