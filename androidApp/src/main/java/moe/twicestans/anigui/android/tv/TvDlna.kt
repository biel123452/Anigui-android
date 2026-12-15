package moe.twicestans.anigui.android.tv

import java.io.StringReader
import java.util.Locale
import java.util.UUID
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

private const val DeviceType = "urn:schemas-upnp-org:device:MediaServer:1"
private const val SoapEnvelope = "http://schemas.xmlsoap.org/soap/envelope/"
private const val Xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
private const val XmlType = "text/xml; charset=utf-8"
private const val DevicePath = "/dlna/device.xml"
private const val ContentPath = "/dlna/content"
private const val ConnectionPath = "/dlna/connection"
internal val TvDlnaControlPaths = setOf(ContentPath, ConnectionPath)

private const val ContentType = "urn:schemas-upnp-org:service:ContentDirectory:1"
private const val ConnectionType = "urn:schemas-upnp-org:service:ConnectionManager:1"

internal class TvDlnaVideo(
    val title: String, val mime: String, val size: Long?, val durationMs: Long,
    converted: Boolean, val read: (TvRequest) -> TvResponse
) {
    val features = "DLNA.ORG_OP=${if (size == null) "00" else "01"};DLNA.ORG_CI=${if (converted) 1 else 0};DLNA.ORG_FLAGS=01100000000000000000000000000000"
    val protocolInfo = "http-get:*:$mime:$features"
}

/** A single, ready-to-play file, exposed as a read-only UPnP AV library. */
internal class TvDlna(val baseUrl: String, private val video: TvDlnaVideo, id: UUID = UUID.randomUUID(),
    private val available: () -> Boolean = { true }) {
    val uuid = "uuid:$id"
    val location = "$baseUrl$DevicePath"
    val targets = listOf("upnp:rootdevice", uuid, DeviceType, ContentType, ConnectionType)
    private val mediaPath = "/dlna/video/$id" + if (video.size == null) ".ts" else ""
    private val services = listOf(
        DlnaService("ContentDirectory", ContentType, ContentPath, listOf(
            Action("GetSearchCapabilities", listOf(out("SearchCaps", "SearchCapabilities"))),
            Action("GetSortCapabilities", listOf(out("SortCaps", "SortCapabilities"))),
            Action("GetSystemUpdateID", listOf(out("Id", "SystemUpdateID", "ui4"))),
            Action("Browse", listOf(
                input("ObjectID", "ObjectID"), input("BrowseFlag", "BrowseFlag"), input("Filter", "Filter"),
                input("StartingIndex", "Index", "ui4"), input("RequestedCount", "Count", "ui4"),
                input("SortCriteria", "SortCriteria"), out("Result", "Result"), out("NumberReturned", "Count", "ui4"),
                out("TotalMatches", "Count", "ui4"), out("UpdateID", "UpdateID", "ui4")
            ))
        )),
        DlnaService("ConnectionManager", ConnectionType, ConnectionPath, listOf(
            Action("GetProtocolInfo", listOf(out("Source", "SourceProtocolInfo"), out("Sink", "SinkProtocolInfo"))),
            Action("GetCurrentConnectionIDs", listOf(out("ConnectionIDs", "CurrentConnectionIDs"))),
            Action("GetCurrentConnectionInfo", listOf(
                input("ConnectionID", "ConnectionID", "i4"), out("RcsID", "RcsID", "i4"), out("AVTransportID", "AVTransportID", "i4"),
                out("ProtocolInfo", "ProtocolInfo"), out("PeerConnectionManager", "ConnectionManager"),
                out("PeerConnectionID", "ConnectionID", "i4"), out("Direction", "Direction"), out("Status", "ConnectionStatus")
            ))
        ))
    )
    private val description = "$Xml<root xmlns=\"urn:schemas-upnp-org:device-1-0\" xmlns:dlna=\"urn:schemas-dlna-org:device-1-0\">" +
        "<specVersion><major>1</major><minor>0</minor></specVersion><device><deviceType>$DeviceType</deviceType>" +
        "<friendlyName>LumeTela TV</friendlyName><manufacturer>LumeTela</manufacturer><modelName>LumeTela TV</modelName>" +
        "<UDN>$uuid</UDN><dlna:X_DLNADOC>DMS-1.50</dlna:X_DLNADOC>" +
        "<serviceList>${services.joinToString("") { it.describe() }}</serviceList></device></root>"

    fun route(req: TvRequest): TvResponse {
        if (req.soapBody != null) {
            val service = services.find { it.path == req.path } ?: return TvResponse(404)
            return try {
                val name = req.soapAction?.removeSurrounding("\"")?.takeIf { it.startsWith("${service.type}#") }
                    ?.substringAfter('#') ?: throw SoapFault(401, "Invalid Action")
                val action = service.actions.find { it.name == name } ?: throw SoapFault(401, "Invalid Action")
                val args = readSoap(req.soapBody, service.type, action)
                val result = when (name) {
                    "GetSearchCapabilities" -> element("SearchCaps", "")
                    "GetSortCapabilities" -> element("SortCaps", "dc:title")
                    "GetSystemUpdateID" -> element("Id", if (available()) "1" else "0")
                    "GetProtocolInfo" -> element("Source", video.protocolInfo) + element("Sink", "")
                    "GetCurrentConnectionIDs" -> element("ConnectionIDs", "0")
                    "GetCurrentConnectionInfo" -> {
                        if (args["ConnectionID"] != "0") throw SoapFault(706, "Invalid Connection Reference")
                        element("RcsID", "-1") + element("AVTransportID", "-1") + element("ProtocolInfo", video.protocolInfo) +
                            element("PeerConnectionManager", "") + element("PeerConnectionID", "-1") +
                            element("Direction", "Output") + element("Status", "OK")
                    }
                    "Browse" -> browse(args)
                    else -> throw SoapFault(401, "Invalid Action")
                }
                soapResponse("<u:${name}Response xmlns:u=\"${service.type}\">$result</u:${name}Response>")
            } catch (fault: SoapFault) {
                soapResponse("<s:Fault><faultcode>s:Client</faultcode><faultstring>UPnPError</faultstring>" +
                    "<detail><UPnPError xmlns=\"urn:schemas-upnp-org:control-1-0\">" +
                    element("errorCode", fault.code.toString()) + element("errorDescription", fault.message.orEmpty()) +
                    "</UPnPError></detail></s:Fault>", 500)
            }
        }
        return when (req.path) {
            DevicePath -> xmlResponse(description, req.head)
            mediaPath -> video.read(req).let { if (it.status in 200..206) it.copy(dlnaFeatures = video.features) else it }
            else -> services.find { it.scpdPath == req.path }?.let { xmlResponse(it.scpd(), req.head) } ?: TvResponse(404)
        }
    }

    private fun browse(args: Map<String, String>): String {
        val id = args.getValue("ObjectID")
        val flag = args.getValue("BrowseFlag")
        val start = uInt(args.getValue("StartingIndex"))
        uInt(args.getValue("RequestedCount")) // Count 0 means all; this server has at most one result.
        if (flag !in setOf("BrowseMetadata", "BrowseDirectChildren")) throw SoapFault(402, "Invalid Args")
        if (id !in setOf("0", "1")) throw SoapFault(701, "No Such Object")
        if (id == "1" && flag == "BrowseDirectChildren") throw SoapFault(710, "No Such Container")
        if (args.getValue("SortCriteria") !in setOf("", "+dc:title", "-dc:title")) {
            throw SoapFault(709, "Unsupported or Invalid Sort Criteria")
        }
        val present = available()
        if (!present && id == "1") throw SoapFault(701, "No Such Object")
        val filters = args.getValue("Filter").split(',').map(String::trim)
        val all = "*" in filters
        val item = if ((!present || start > 0) && flag == "BrowseDirectChildren") "" else if (id == "0" && flag == "BrowseMetadata") {
            "<container id=\"0\" parentID=\"-1\" restricted=\"1\" searchable=\"0\"" +
                (if (all || "@childCount" in filters || "container@childCount" in filters) " childCount=\"${if (present) 1 else 0}\"" else "") + ">" +
                element("dc:title", "LumeTela TV") + element("upnp:class", "object.container.storageFolder") + "</container>"
        } else {
            "<item id=\"1\" parentID=\"0\" restricted=\"1\">" + element("dc:title", video.title) +
                element("upnp:class", "object.item.videoItem") + buildString {
                if (!all && filters.none { it == "res" || it.startsWith("res@") }) return@buildString
                append("<res protocolInfo=\"${xmlEscape(video.protocolInfo)}\"")
                if (video.size != null && (all || "res@size" in filters)) append(" size=\"${video.size}\"")
                if (video.durationMs > 0 && (all || "res@duration" in filters)) {
                    val ms = video.durationMs
                    val duration = String.format(Locale.ROOT, "%d:%02d:%02d.%03d", ms / 3_600_000, ms / 60_000 % 60,
                        ms / 1_000 % 60, ms % 1_000)
                    append(" duration=\"$duration\"")
                }
                append(">${xmlEscape("$baseUrl$mediaPath")}</res>")
            } + "</item>"
        }
        val didl = "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" " +
            "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">" +
            "$item</DIDL-Lite>"
        return element("Result", didl) + element("NumberReturned", if (item.isEmpty()) "0" else "1") +
            element("TotalMatches", if (present || flag == "BrowseMetadata") "1" else "0") +
            element("UpdateID", if (present) "1" else "0")
    }
}

private class SoapFault(val code: Int, message: String) : Exception(message)

private fun readSoap(body: ByteArray, type: String, action: Action): Map<String, String> {
    val invalid = { SoapFault(402, "Invalid Args") }
    val xml = body.toString(Charsets.UTF_8).removePrefix("\uFEFF")
    // A Reader fixes the encoding. Refuse markup declarations before parsing so no DTD or external entity can run.
    if ("<!" in xml) throw invalid()
    val document = try {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val builder = factory.newDocumentBuilder().apply { setErrorHandler(DefaultHandler()) }
        builder.parse(InputSource(StringReader(xml)))
    } catch (_: Exception) { throw invalid() }
    val envelope = document.documentElement ?: throw invalid()
    if (envelope.localName != "Envelope" || envelope.namespaceURI != SoapEnvelope) throw invalid()
    val soapBody = envelope.childElements().singleOrNull { it.localName == "Body" && it.namespaceURI == SoapEnvelope }
        ?: throw invalid()
    val node = soapBody.childElements().singleOrNull() ?: throw invalid()
    if (node.localName != action.name || node.namespaceURI != type) throw invalid()
    val inputs = action.args.filter { it.direction == "in" }.map { it.name }.toSet()
    val args = node.childElements()
    if (args.size != inputs.size || args.map { it.localName }.toSet() != inputs ||
        args.any { it.childElements().isNotEmpty() || (it.namespaceURI != null && it.namespaceURI != type) }) throw invalid()
    return args.associate { it.localName to it.textContent.trim() }
}

private fun Element.childElements() = (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }
private fun uInt(value: String) = value.toLongOrNull()?.takeIf { it in 0..0xFFFF_FFFFL }
    ?: throw SoapFault(402, "Invalid Args")

private fun soapResponse(content: String, status: Int = 200): TvResponse = xmlResponse(
    "$Xml<s:Envelope xmlns:s=\"$SoapEnvelope\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">" +
        "<s:Body>$content</s:Body></s:Envelope>"
).copy(status = status)

private fun xmlResponse(xml: String, head: Boolean = false) = tvBytes(xml.toByteArray(Charsets.UTF_8), XmlType, head)
private fun element(name: String, value: String) = "<$name>${xmlEscape(value)}</$name>"
private fun xmlEscape(value: String) = buildString {
    for (char in value) when (char) {
        '&' -> append("&amp;")
        '<' -> append("&lt;")
        '>' -> append("&gt;")
        '"' -> append("&quot;")
        '\'' -> append("&apos;")
        else -> if (char in ' '..'\uD7FF' || char in '\uD800'..'\uFFFD' || char in "\t\r\n") append(char)
    }
}

private data class Argument(val name: String, val direction: String, val variable: String, val type: String)
private fun input(name: String, variable: String, type: String = "string") = Argument(name, "in", variable, type)
private fun out(name: String, variable: String, type: String = "string") = Argument(name, "out", variable, type)
private data class Action(val name: String, val args: List<Argument>)
private data class DlnaService(val name: String, val type: String, val path: String, val actions: List<Action>) {
    val scpdPath = "$path.xml"
    fun describe() = "<service><serviceType>$type</serviceType><serviceId>urn:upnp-org:serviceId:$name</serviceId>" +
        "<SCPDURL>$scpdPath</SCPDURL><controlURL>$path</controlURL><eventSubURL></eventSubURL></service>"

    private fun variableName(arg: Argument) = when (arg.variable) {
        "SearchCapabilities", "SortCapabilities", "SystemUpdateID", "SourceProtocolInfo", "SinkProtocolInfo",
        "CurrentConnectionIDs" -> arg.variable
        else -> "A_ARG_TYPE_${arg.variable}"
    }

    fun scpd() = buildString {
        append("$Xml<scpd xmlns=\"urn:schemas-upnp-org:service-1-0\"><specVersion><major>1</major><minor>0</minor></specVersion>")
        append("<actionList>")
        for (action in actions) {
            append("<action><name>${action.name}</name><argumentList>")
            for (arg in action.args) append("<argument><name>${arg.name}</name><direction>${arg.direction}</direction>" +
                "<relatedStateVariable>${variableName(arg)}</relatedStateVariable></argument>")
            append("</argumentList></action>")
        }
        append("</actionList><serviceStateTable>")
        for (arg in actions.flatMap { it.args }.distinctBy { it.variable }) {
            append("<stateVariable sendEvents=\"no\"><name>${variableName(arg)}</name><dataType>${arg.type}</dataType>")
            val values = when (arg.variable) {
                "BrowseFlag" -> listOf("BrowseMetadata", "BrowseDirectChildren")
                "Direction" -> listOf("Input", "Output")
                "ConnectionStatus" -> listOf("OK", "ContentFormatMismatch", "InsufficientBandwidth", "UnreliableChannel", "Unknown")
                else -> emptyList()
            }
            if (values.isNotEmpty()) append(values.joinToString("", "<allowedValueList>", "</allowedValueList>") {
                element("allowedValue", it)
            })
            append("</stateVariable>")
        }
        append("</serviceStateTable></scpd>")
    }
}
