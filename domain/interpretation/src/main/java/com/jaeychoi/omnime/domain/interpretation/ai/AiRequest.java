package com.jaeychoi.omnime.domain.interpretation.ai;

import java.net.URI;
import java.util.List;

public record AiRequest(String systemPrompt, String text, List<URI> imageUrls) {
    public AiRequest {
        imageUrls = imageUrls == null ? List.of() : List.copyOf(imageUrls);
    }
}
