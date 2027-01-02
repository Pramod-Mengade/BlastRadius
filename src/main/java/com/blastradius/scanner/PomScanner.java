
package com.blastradius.scanner;

import com.blastradius.model.DependencyInfo;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

@Component
public class PomScanner {

    private static final String MAVEN_NAMESPACE =
            "http://maven.apache.org/POM/4.0.0";

    public List<DependencyInfo> scanDependencies(Path pomPath) {

        List<DependencyInfo> dependencies = new ArrayList<>();

        try {
            DocumentBuilderFactory factory =
                    DocumentBuilderFactory.newInstance();

            factory.setNamespaceAware(true);

            factory.setFeature(
                    "http://apache.org/xml/features/disallow-doctype-decl",
                    true
            );

            Document document = factory
                    .newDocumentBuilder()
                    .parse(pomPath.toFile());

            NodeList nodes = document
                    .getElementsByTagNameNS(
                            MAVEN_NAMESPACE,
                            "dependency"
                    );

            for (int i = 0; i < nodes.getLength(); i++) {

                Element dependency = (Element) nodes.item(i);

                String groupId = getDirectChildValue(
                        dependency, "groupId"
                );

                String artifactId = getDirectChildValue(
                        dependency, "artifactId"
                );

                String version = getDirectChildValue(
                        dependency, "version"
                );

                String scope = getDirectChildValue(
                        dependency, "scope"
                );

                if (scope == null) {
                    scope = "compile";
                }

                dependencies.add(
                        new DependencyInfo(
                                groupId,
                                artifactId,
                                version,
                                scope
                        )
                );
            }

        } catch (Exception e) {
            throw new RuntimeException(
                    "Failed to scan Maven pom.xml", e
            );
        }

        return dependencies;
    }

    private String getDirectChildValue(
            Element parent, String tagName) {

        NodeList children = parent.getChildNodes();

        for (int i = 0; i < children.getLength(); i++) {

            Node node = children.item(i);

            if (node instanceof Element element
                    && MAVEN_NAMESPACE.equals(
                    element.getNamespaceURI())
                    && tagName.equals(element.getLocalName())) {

                return element.getTextContent().trim();
            }
        }

        return null;
    }
}
