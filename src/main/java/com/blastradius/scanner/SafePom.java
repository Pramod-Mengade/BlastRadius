package com.blastradius.scanner;

import org.apache.maven.model.building.ModelSource2;
import org.xml.sax.SAXException;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

/** Validate the same bytes Maven will parse. Only follow parents inside the scan root. */
final class SafePom implements ModelSource2 {
    private final Path file;
    private final Path root;
    private final byte[] bytes;

    SafePom(Path file, Path root) throws IOException {
        this.file = file.toRealPath();
        this.root = root.toRealPath();
        if (!this.file.startsWith(this.root) || !Files.isRegularFile(this.file)) {
            throw new IOException("POM outside scan root or not a regular file");
        }
        try (var input = Files.newInputStream(this.file)) {
            int limit = 8 * 1024 * 1024;
            bytes = input.readNBytes(limit + 1);
            if (bytes.length > limit) throw new IOException("POM exceeds 8 MiB");
        }
        try {
            var factory = DocumentBuilderFactory.newNSInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            var project = factory.newDocumentBuilder().parse(getInputStream()).getDocumentElement();
            String ns = project.getNamespaceURI();
            if (!"project".equals(project.getLocalName())
                    || (ns != null && !"http://maven.apache.org/POM/4.0.0".equals(ns))) {
                throw new IOException("Expected Maven project");
            }
        } catch (ParserConfigurationException | SAXException e) {
            throw new IOException("Invalid or unsafe POM", e);
        }
    }

    public InputStream getInputStream() { return new ByteArrayInputStream(bytes); }
    public String getLocation() { return file.toString(); }
    public URI getLocationURI() { return file.toUri(); }

    public ModelSource2 getRelatedSource(String relativePath) {
        Path parent = file.resolveSibling(relativePath).normalize();
        if (!parent.startsWith(root)) return null;
        if (Files.isDirectory(parent)) parent = parent.resolve("pom.xml");
        if (!Files.exists(parent)) return null;
        try {
            return new SafePom(parent, root);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
