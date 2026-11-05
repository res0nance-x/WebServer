# Local Web Server
A lightweight, modern web server built in Kotlin with directory browsing and media streaming capabilities. Intended to be run locally on your LAN for viewing and playing files on other computers/devices.

- Browse files and folders
- Sort by name, size, or modification date
- Play audio, video and view images
- Audio and video files are seekable allowing skipping backwards and forwards.
- Optional toggle for automatically playing audio, video and viewing images in sequence without intervention.
	-	Audio Playback - Built-in HTML5 audio player for MP3, FLAC, AAC, OGG, WAV, and WMA files
	-	Video Playback - Embedded video player for MP4, WebM, and OGV formats
	-	Image Preview - Direct display of images (JPG, PNG, GIF, WebP, SVG, BMP)
- View HTML as source, or cntrl-click to open as HTML.

## Keyboard Shortcuts & Interactions
### Mouse Interactions
- Ctrl+Click (or Cmd+Click on Mac) - Opens HTML files rendered as HTML in browser instead of viewing HTML code
- Regular Click - view file or mavigate to folder

### Keyboard Navigation
- Navigate files in the directory list with the up (↑) and down (↓) arrows and then selecting a file or subdirectory with enter.
- Exit viewing of media by pressing escape.
- Open media in a seperate tab with ctrl-enter
	- If you open html in view you will see HTML code. If you open with ctrl-enter it will open it as a webpage. [TODO: Need to add long-click for touch devices later]
- Go to parent directory with backspace

### Search/Filter
- Select filter area and start Files and folders are filtered as you type in the search box. Filter is case-insensitive
- Sort Controls - Click column headers or sort buttons to reorder files
- Responsive Layout - Touch-friendly on mobile devices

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
