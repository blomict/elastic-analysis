package com.blomict.elasticanalysis.ingest.kamer;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Reads a page of the Tweede Kamer SyncFeed for documents. The page is Atom 1.0; each entry's
 * content holds a {@code document} element in the Kamer's tkData namespace.
 *
 * <p>The parser streams (StAX), refuses document type declarations and never resolves external
 * entities, so a hostile page cannot read local files or reach other hosts (XXE).
 */
public final class KamerFeedParser {

  static final String ATOM = "http://www.w3.org/2005/Atom";
  static final String TK = "http://www.tweedekamer.nl/xsd/tkData/v1-0";

  private static final Set<String> FIELDS =
      Set.of("titel", "onderwerp", "soort", "datum", "documentNummer");

  private final XMLInputFactory factory;

  /** Creates a parser that refuses DTDs and external entities. */
  public KamerFeedParser() {
    factory = XMLInputFactory.newFactory();
    factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
    factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
  }

  /**
   * Parses one page.
   *
   * @param xml the page's bytes
   * @return the page
   * @throws FeedFormatException if the bytes are not a SyncFeed page
   */
  public FeedPage parse(byte[] xml) throws FeedFormatException {
    try {
      XMLStreamReader reader = factory.createXMLStreamReader(new ByteArrayInputStream(xml));
      try {
        return readFeed(reader);
      } finally {
        reader.close();
      }
    } catch (XMLStreamException e) {
      throw new FeedFormatException("not a readable SyncFeed page: " + e.getMessage(), e);
    }
  }

  private static FeedPage readFeed(XMLStreamReader reader)
      throws XMLStreamException, FeedFormatException {
    // nextTag() fails on anything but a root element, a document type declaration included.
    reader.nextTag();
    if (!isAtom(reader, "feed")) {
      throw new FeedFormatException("not an Atom feed: " + reader.getName());
    }
    List<FeedEntry> entries = new ArrayList<>();
    URI next = null;
    URI resume = null;
    while (reader.hasNext()) {
      if (reader.next() != XMLStreamConstants.START_ELEMENT) {
        continue;
      }
      if (isAtom(reader, "entry")) {
        entries.add(readEntry(reader));
      } else if (isAtom(reader, "link")) {
        String rel = reader.getAttributeValue(null, "rel");
        if ("next".equals(rel)) {
          next = href(reader);
        } else if ("resume".equals(rel)) {
          resume = href(reader);
        }
      }
    }
    return new FeedPage(entries, next, resume);
  }

  private static FeedEntry readEntry(XMLStreamReader reader)
      throws XMLStreamException, FeedFormatException {
    String id = null;
    boolean deleted = false;
    String mediaType = null;
    URI enclosure = null;
    Map<String, String> fields = new HashMap<>();
    while (true) {
      int event = reader.next();
      if (event == XMLStreamConstants.END_ELEMENT && isAtom(reader, "entry")) {
        break;
      }
      if (event != XMLStreamConstants.START_ELEMENT) {
        continue;
      }
      if (isAtom(reader, "link")) {
        if ("enclosure".equals(reader.getAttributeValue(null, "rel"))) {
          enclosure = href(reader);
        }
      } else if (isTk(reader, "document")) {
        id = required(reader, "id");
        deleted = "true".equals(reader.getAttributeValue(TK, "verwijderd"));
        mediaType = reader.getAttributeValue(TK, "contentType");
      } else if (TK.equals(reader.getNamespaceURI()) && FIELDS.contains(reader.getLocalName())) {
        String name = reader.getLocalName();
        String text = reader.getElementText().strip();
        if (!text.isEmpty()) {
          fields.put(name, text);
        }
      }
    }
    if (id == null) {
      throw new FeedFormatException("an entry has no tkData document");
    }
    return new FeedEntry(
        id,
        deleted,
        mediaType,
        enclosure,
        fields.get("titel"),
        fields.get("onderwerp"),
        fields.get("soort"),
        fields.get("datum"),
        fields.get("documentNummer"));
  }

  private static boolean isAtom(XMLStreamReader reader, String name) {
    return ATOM.equals(reader.getNamespaceURI()) && name.equals(reader.getLocalName());
  }

  private static boolean isTk(XMLStreamReader reader, String name) {
    return TK.equals(reader.getNamespaceURI()) && name.equals(reader.getLocalName());
  }

  private static URI href(XMLStreamReader reader) throws FeedFormatException {
    String href = required(reader, "href");
    try {
      return URI.create(href);
    } catch (IllegalArgumentException e) {
      throw new FeedFormatException("not a URI: " + href, e);
    }
  }

  private static String required(XMLStreamReader reader, String attribute)
      throws FeedFormatException {
    String value = reader.getAttributeValue(null, attribute);
    if (value == null) {
      throw new FeedFormatException(
          "<" + reader.getLocalName() + "> has no " + attribute + " attribute");
    }
    return value;
  }
}
