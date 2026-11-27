import org.nanohttpd.protocols.http.response.Response
import r3.content.BinaryContent
import r3.content.Content
import r3.encryption.EncryptedSource
import r3.hash.hash256
import r3.http.ContentHandler
import r3.http.HandlerFactory
import r3.http.WebServer
import r3.io.consistentFile
import r3.math.EncryptedSequence
import r3.org.json.JSONObject
import r3.pack.*
import r3.pke.Password256
import r3.source.FileSource
import java.io.File

internal const val PACK_VIEWER_PATH = "/__pack_viewer__"
internal const val PACK_VIEWER_INFO_PATH = "/__pack_viewer_info__"
internal const val PACK_VIEWER_CSP =
	"default-src 'self' data: blob: 'unsafe-inline' 'unsafe-eval'; img-src 'self' data: blob:; media-src 'self' data: blob:; connect-src 'self'; font-src 'self' data:; object-src 'none'; base-uri 'self';"

private fun readPassword(prompt: String = "Enter password for encrypted pack: "): String {
	val console = System.console()
	if (console != null) {
		val chars = console.readPassword(prompt)
		if (chars != null) {
			return String(chars)
		}
	}
	print(prompt)
	System.out.flush()
	return readlnOrNull() ?: ""
}

internal fun loadPackViewerHtmlBytes(): ByteArray? {
	val resourcePath = "playlist/index.html"
	val stream = Thread.currentThread().contextClassLoader?.getResourceAsStream(resourcePath)
		?: WebServer::class.java.classLoader.getResourceAsStream(resourcePath)
	return stream?.use { it.readBytes() }
}

internal fun createPackViewerHandlers(
	pack: Pack,
	packName: String,
	loose: Boolean = false
): List<ContentHandler> {
	val viewerBytes = loadPackViewerHtmlBytes()
	fun viewerContent(): BinaryContent? = viewerBytes?.let { BinaryContent(it, "index.html", "html") }
	val infoBytes = JSONObject().put("name", packName).toString().toByteArray(Charsets.UTF_8)

	return listOf(
		HandlerFactory.createLogRouter(),
		object : ContentHandler {
			override fun handle(header: JSONObject, content: Content?): Content? {
				return when (header.optString("path", "")) {
					"/", PACK_VIEWER_PATH -> viewerContent()
					PACK_VIEWER_INFO_PATH -> BinaryContent(infoBytes, "pack_info.json", "json")
					else -> null
				}
			}

			override fun onResponse(header: JSONObject, response: Response) {
				if (header.optString("path", "") == PACK_VIEWER_PATH) {
					response.addHeader("Content-Security-Policy", PACK_VIEWER_CSP)
				}
			}
		},
		HandlerFactory.createPackHandler(pack, loose = loose),
		ContentHandler { header, _ ->
			if (header.optString("path", "") == "/index.html") {
				viewerContent()
			} else {
				null
			}
		}
	)
}

private fun openAsPack(file: File, passwordStr: String?): Pack? {
	val nameLower = file.name.lowercase()
	return when {
		nameLower.endsWith(".zip") -> {
			try {
				ZipPack(file)
			} catch (e: Exception) {
				System.err.println("Error reading zip file '${file.name}': ${e.message}")
				null
			}
		}

		nameLower.endsWith(".pack") -> {
			try {
				BinaryPack(FileSource(file))
			} catch (e: Exception) {
				System.err.println("Error reading pack file '${file.name}': ${e.message}")
				null
			}
		}

		nameLower.endsWith(".epack") -> {
			val pass = passwordStr?.takeIf { it.isNotEmpty() }
				?: readPassword("Enter password for ${file.name}: ")
			if (pass.isEmpty()) {
				System.err.println("Error: Password is required to decrypt ${file.name}")
				return null
			}
			try {
				val p256 = Password256(pass.toByteArray().hash256())
				val sequence = EncryptedSequence.createSequence(p256)
				val encryptedSrc = EncryptedSource(sequence, FileSource(file))
				val pack = BinaryPack(encryptedSrc)
				// Validate decryption by touching keys
				pack.count()
				pack
			} catch (e: Exception) {
				System.err.println("Error: Failed to open encrypted pack (invalid password or corrupted file): ${e.message}")
				null
			}
		}

		else -> {
			System.err.println("Error: Unsupported file format '${file.name}'. Supported formats: .pack, .epack, .zip")
			null
		}
	}
}

fun main(args: Array<String>) {
	// Default values
	var target = "."
	var host: String? = null
	var port = 80
	var password: String? = null
	var showHelp = false
	var loose = false
	fun printUsage() {
		println("Usage: WebServer [options] [directory | archive.pack | archive.epack | archive.zip]")
		println("Options:")
		println("  --host HOST, -h HOST         Set the host to bind (optional). If '-h' is provided without a value it will show this help.")
		println("  --port PORT, -p PORT         Set the port to listen on (default 80)")
		println("  --password PASS, --pass PASS Set the password for encrypted (.epack) files (optional; prompts if omitted)")
		println("  --loose, -l                  Forgiving URL matching (case-insensitive, ignore URL encoding escapes, path robust)")
		println("  -?, --help, help, ?          Show this help message")
		println()
		println("Notes:")
		println("  The first non-option argument that is not 'help' or '?' is treated as the target to serve.")
		println("  Supported targets:")
		println("    - Directory: served via Pack Viewer (website, directory listing, slideshow)")
		println("    - .zip: served as a ZIP archive pack")
		println("    - .pack: served as an unencrypted binary pack")
		println("    - .epack: served as an encrypted binary pack (password required)")
	}

	var pipelineInput: String? = null
	// Parse all arguments. The first token that does NOT start with '-' is the target, except 'help' or '?'.
	var idx = 0
	while (idx < args.size) {
		val a = args[idx]
		// Recognize explicit help tokens even if they are not prefixed with '-'
		if (!a.startsWith("-")) {
			if (a == "help" || a == "?") {
				showHelp = true
				break
			}
			if (a.contains("[") && a.contains("]")) {
				pipelineInput = a
			} else if (target == ".") {
				target = a
			} else {
				// If target already set, warn and ignore extra positional args
				System.err.println("Warning: extra positional argument '$a' will be ignored")
			}
			idx += 1
			continue
		}
		// Handle long-form with '=' first: --host=..., --port=..., --password=... and help flags
		when {
			a == "-?" || a == "--help" || a == "-help" -> {
				showHelp = true
			}

			a.startsWith("--host=") -> host = a.substringAfter("=")
			a == "--host" -> {
				if (idx + 1 < args.size && !args[idx + 1].startsWith("-")) {
					host = args[idx + 1]
					idx += 1
				} else {
					System.err.println("Warning: --host provided but no host value found; keeping default (null)")
				}
			}
			// '-h' is ambiguous: if followed by a non-option it's the host, otherwise treat as help
			a == "-h" -> {
				if (idx + 1 < args.size && !args[idx + 1].startsWith("-")) {
					host = args[idx + 1]
					idx += 1
				} else {
					showHelp = true
				}
			}

			a.startsWith("--port=") -> {
				port = a.substringAfter("=").toIntOrNull() ?: run {
					System.err.println("Warning: invalid port in '$a', using default $port")
					port
				}
			}

			a == "--port" -> {
				if (idx + 1 < args.size && !args[idx + 1].startsWith("-")) {
					port = args[idx + 1].toIntOrNull() ?: run {
						System.err.println("Warning: invalid port '${args[idx + 1]}', using default $port")
						port
					}
					idx += 1
				} else {
					System.err.println("Warning: --port provided but no port value found; keeping default $port")
				}
			}

			a == "-p" -> {
				if (idx + 1 < args.size && !args[idx + 1].startsWith("-")) {
					port = args[idx + 1].toIntOrNull() ?: run {
						System.err.println("Warning: invalid port '${args[idx + 1]}', using default $port")
						port
					}
					idx += 1
				} else {
					System.err.println("Warning: -p provided but no port value found; keeping default $port")
				}
			}

			a.startsWith("--password=") -> password = a.substringAfter("=")
			a.startsWith("--pass=") -> password = a.substringAfter("=")
			a == "--password" || a == "--pass" -> {
				if (idx + 1 < args.size && !args[idx + 1].startsWith("-")) {
					password = args[idx + 1]
					idx += 1
				} else {
					System.err.println("Warning: $a provided but no password value found")
				}
			}

			a == "--loose" || a == "-l" || a == "--loose=true" -> {
				loose = true
			}

			a == "--loose=false" -> {
				loose = false
			}

			else -> {
				// unknown option - print usage and exit
				System.err.println("Unrecognized option: '$a'")
				printUsage()
				return
			}
		}

		idx += 1
	}

	if (showHelp) {
		printUsage()
		return
	}
	// Normalize target path and verify it exists
	val targetFile: File = File(target).consistentFile()
	if (!targetFile.exists()) {
		System.err.println("Error: Specified target '$target' does not exist.")
		return
	}
	val handlers: List<ContentHandler> = if (pipelineInput != null) {
		println("Loading dynamic pipeline: $pipelineInput")
		r3.http.buildPipelineFromCli(pipelineInput)
	} else if (targetFile.isDirectory) {
		val displayName = targetFile.name.ifBlank { targetFile.absolutePath }
		val dirPack = DirPack(targetFile)
		println("Serving directory: ${targetFile.absolutePath}${if (loose) " [loose matching]" else ""}")
		createPackViewerHandlers(dirPack, displayName, loose = loose)
	} else if (targetFile.isFile) {
		val pack = openAsPack(targetFile, password) ?: return
		println("Serving pack '${targetFile.name}' (${pack.count()} items)${if (loose) " [loose matching]" else ""}")
		createPackViewerHandlers(pack, targetFile.name, loose = loose)
	} else {
		System.err.println("Error: Specified target '$target' is neither a regular directory nor a file.")
		return
	}

	println("Starting web server on port $port${if (host != null) ", binding host '$host'" else ""}")
	val tmpFileDir = File("tmp")
	Runtime.getRuntime().addShutdownHook(Thread {
		tmpFileDir.deleteRecursively()
	})
	val server = WebServer(
		host,
		port,
		tmpFileDir
	)
	server.handlers.addAll(handlers)

	server.start(0, false)
	val actualPort = server.myServerSocket?.localPort ?: port
	val inetAddr = server.myServerSocket?.inetAddress
	if (inetAddr == null || inetAddr.isAnyLocalAddress) {
		println("Listening on:")
		println("  http://localhost:$actualPort")
		try {
			val interfaces = java.net.NetworkInterface.getNetworkInterfaces()
			if (interfaces != null) {
				for (iface in interfaces) {
					if (iface.isUp && !iface.isLoopback) {
						for (addr in iface.inetAddresses) {
							if (!addr.isLinkLocalAddress) {
								val hostAddress = if (addr is java.net.Inet6Address) {
									"[${addr.hostAddress}]"
								} else {
									addr.hostAddress
								}
								println("  http://$hostAddress:$actualPort")
							}
						}
					}
				}
			}
		} catch (e: Exception) {
			// ignore
		}
	} else {
		val hostAddress = if (inetAddr is java.net.Inet6Address) {
			"[${inetAddr.hostAddress}]"
		} else {
			inetAddr.hostAddress
		}
		println("Listening on http://$hostAddress:$actualPort")
	}
}