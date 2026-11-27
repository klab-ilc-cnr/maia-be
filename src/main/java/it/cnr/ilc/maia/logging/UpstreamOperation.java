package it.cnr.ilc.maia.logging;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

record UpstreamOperation(String route, String name) {

    private record Known(String method, PathPattern pattern, String name) {
        Known(String method, String route, String name) {
            this(method, PathPatternParser.defaultInstance.parse(route), name);
        }
    }

    private static final List<Known> KNOWN = List.of(
            new Known("GET", "/texto/user/me", "current_texto_user"),
            new Known("GET", "/texto/user/home", "corpus_home"),
            new Known("GET", "/texto/user/{userId}/home", "corpus_home"),
            new Known("GET", "/texto/user/tree", "corpus_tree"),
            new Known("GET", "/texto/user/{userId}/tree", "corpus_tree"),
            new Known("GET", "/texto/layer/list", "list_annotation_layers"),
            new Known("GET", "/texto/layer/{layerId}/features", "list_layer_features"),
            new Known("GET", "/texto/tagset/list", "list_tagsets"),
            new Known("GET", "/texto/tagset/{tagsetId}/items", "list_tagset_items"),
            new Known("GET", "/texto/util/upos", "list_pos_tags"),
            new Known("GET", "/texto/util/resource/{resourceId}/sections", "list_text_sections"),
            new Known("POST", "/texto/util/kwic", "search_text_kwic"),
            new Known("POST", "/texto/util/ais", "search_annotations"),
            new Known("GET", "/lexo/repository/namespaces", "list_lexo_namespaces"),
            new Known("GET", "/lexo/data/dictionaryEntry", "read_dictionary_entry"),
            new Known("POST", "/lexo/data/dictionaryEntries", "list_dictionary_entries"),
            new Known("POST", "/lexo/data/lexicalEntries", "list_lexical_entries"));

    static UpstreamOperation from(HttpServletRequest request) {
        String mvcRoute = RequestLog.route(request);
        if (request != null) {
            // Compare the incoming path, but only return constants, never a path from the request.
            PathContainer path = PathContainer.parsePath(request.getServletPath());
            for (Known known : KNOWN) {
                if (known.method().equals(request.getMethod()) && known.pattern().matches(path)) {
                    return new UpstreamOperation(known.pattern().getPatternString(), known.name());
                }
            }
        }
        return new UpstreamOperation(mvcRoute, "-");
    }
}
