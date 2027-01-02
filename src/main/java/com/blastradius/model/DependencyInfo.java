
package com.blastradius.model;

public class DependencyInfo {

    private String groupId;
    private String artifactId;
    private String version;
    private String scope;

    public DependencyInfo(String groupId, String artifactId,
                          String version, String scope) {
        this.groupId = groupId;
        this.artifactId = artifactId;
        this.version = version;
        this.scope = scope;
    }

    public String getGroupId() {
        return groupId;
    }

    public String getArtifactId() {
        return artifactId;
    }

    public String getVersion() {
        return version;
    }

    public String getScope() {
        return scope;
    }

    @Override
    public String toString() {
        return groupId + ":" + artifactId + ":" + version
                + ":" + scope;
    }
}
