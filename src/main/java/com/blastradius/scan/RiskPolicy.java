package com.blastradius.scan;

import com.blastradius.reachability.ReachabilityEngine.Classification;
import com.blastradius.risk.RiskAnalyzer.Assessment;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties("blastradius.policy")
public record RiskPolicy(@DefaultValue("85") int failAtScore, @DefaultValue("true") boolean failReachable,
                         @DefaultValue("true") boolean failPartial) {
    public RiskPolicy {
        if (failAtScore < 1 || failAtScore > 100) throw new IllegalArgumentException("Score must be 1 to 100");
    }

    public record Decision(RiskPolicy rules, boolean passed, List<String> violations) {}

    static boolean partial(Assessment assessment) {
        return !assessment.incompleteLookups().isEmpty() || !assessment.diagnostics().isEmpty()
                || assessment.ranked().stream().anyMatch(r -> !r.finding().gaps().isEmpty());
    }

    public Decision evaluate(Assessment assessment) {
        var reasons = new ArrayList<String>();
        if (partial(assessment) && failPartial) reasons.add("Incomplete analysis");
        for (var risk : assessment.ranked()) {
            var finding = risk.finding();
            var key = finding.key();
            String id = key.target().name() + "@" + key.target().version() + " " + key.advisoryId();
            if (risk.score() >= failAtScore) reasons.add(id + " scored " + risk.score() + " ≥ " + failAtScore);
            if (failReachable && finding.classification() == Classification.REACHABLE) reasons.add(id + " reachable");
        }
        return new Decision(this, reasons.isEmpty(), List.copyOf(reasons));
    }
}
