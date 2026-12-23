package gov.ssm.auth.service;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public final class ResearchDomains {
    public static final String FIELD_KEY = "researchDomains";
    public static final String OTHER_FIELD_KEY = "researchDomainOther";
    public static final String OTHER = "Other (Please Specify)";
    private static final List<String> DEFAULT_OPTIONS = List.of(
            "Artificial Intelligence (AI)", "Machine Learning (ML)", "Generative AI", "Cloud Computing",
            "Cybersecurity", "Data Science & Analytics", "Deep Learning (DL)", "Full Stack Development",
            "DevOps & Site Reliability Engineering", "Internet of Things (IoT)", "Blockchain Technology",
            "Big Data & Data Engineering", "Computer Vision", "Robotics & Automation",
            "Mobile Application Development", "Web Development", "Quantum Computing", "Software Engineering",
            "Networking & Infrastructure", "Embedded Systems", "Digital Twin", OTHER);

    private ResearchDomains() {}

    private static final List<String> options = new CopyOnWriteArrayList<>(DEFAULT_OPTIONS);

    public static List<String> options() { return List.copyOf(options); }

    public static synchronized void add(String label) {
        String clean = label == null ? "" : label.trim().replaceAll("\\s+", " ");
        if (clean.isBlank() || clean.length() > 120) throw new IllegalArgumentException("Enter a domain name up to 120 characters.");
        if (options.stream().anyMatch(item -> item.equalsIgnoreCase(clean))) throw new IllegalArgumentException("That research domain already exists.");
        int otherIndex = options.indexOf(OTHER);
        options.add(otherIndex < 0 ? options.size() : otherIndex, clean);
    }

    public static synchronized void remove(String label) {
        if (OTHER.equals(label)) throw new IllegalArgumentException("The Other option cannot be removed.");
        if (!options.remove(label)) throw new IllegalArgumentException("Research domain not found.");
    }
}
