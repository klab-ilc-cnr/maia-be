package it.cnr.ilc.maia.controller;

import it.cnr.ilc.maia.RestExceptionHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.DefaultUriBuilderFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(OutputCaptureExtension.class)
class ExpectedRejectionTest {

    @Test
    void referencedEntriesAreNotDeletedAndIdentifiersAreNotLogged(CapturedOutput output) throws Exception {
        var lexo = new LexoController();
        var textoClient = new RestTemplate();
        textoClient.setUriTemplateHandler(new DefaultUriBuilderFactory("http://unused.invalid/texto"));
        ReflectionTestUtils.setField(lexo, "textoRestTemplate", textoClient);
        var textoStub = MockRestServiceServer.bindTo(textoClient).build();
        textoStub.expect(ExpectedCount.times(3), requestTo(startsWith("http://unused.invalid/texto/annotationFeature/list?")))
                .andRespond(withSuccess("[{\"id\":1}]", MediaType.APPLICATION_JSON));
        var lexoClient = new RestTemplate();
        ReflectionTestUtils.setField(lexo, "restTemplate", lexoClient);
        // No LexO requests are permitted after the TexO reference check.
        var lexoStub = MockRestServiceServer.bindTo(lexoClient).build();
        var mvc = MockMvcBuilders.standaloneSetup(lexo).setControllerAdvice(new RestExceptionHandler()).build();

        for (String target : new String[]{"form", "lexicalSense", "lexicalEntry"}) {
            mvc.perform(get("/lexo/delete/" + target).param("id", "private-lexo-identifier")
                            .header("Authorization", "Bearer stub-secret-token")
                            .with(request -> { lexo.httpServletRequest = request; return request; }))
                    .andExpect(status().isInternalServerError())
                    .andExpect(status().reason("Deletion not allowed: entity is referenced by existing annotations."));
        }
        textoStub.verify();
        lexoStub.verify();
        assertThat(output.getAll().lines().filter(line -> line.contains("event=lexo_delete_rejected"))).hasSize(3);
        assertThat(output.getAll()).doesNotContain("private-lexo-identifier", "stub-secret-token");
    }

    @Test
    void malformedSearchModesLogSpecificReasonsWithoutSearchTerms(CapturedOutput output) throws Exception {
        var texto = new TextoController();
        texto.environment = new MockEnvironment();
        var mvc = MockMvcBuilders.standaloneSetup(texto).setControllerAdvice(new RestExceptionHandler()).build();
        for (String route : new String[]{"kwic", "search", "search-filter-values"}) {
            mvc.perform(post("/texto/util/" + route).contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"start":0,"end":10,"filters":{"searchMode":"invalid-private-mode","searchValue":"private-search-term"}}
                                    """)
                            .with(request -> { texto.httpServletRequest = request; return request; }))
                    .andExpect(status().isInternalServerError()).andExpect(status().reason("searchMode unknown"));
        }
        mvc.perform(post("/texto/util/search").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"start":0,"end":10,"filters":{"searchMode":"form","searchValue":"private-search-term","cooccurValue":"private-cooccurrence-term"}}
                                """)
                        .with(request -> { texto.httpServletRequest = request; return request; }))
                .andExpect(status().isInternalServerError()).andExpect(status().reason("co-occurrence mode missing"));
        assertThat(output.getAll().lines().filter(line -> line.contains("event=search_request_rejected"))).hasSize(4);
        assertThat(output.getAll()).contains("reason=SEARCH_MODE_UNKNOWN", "reason=COOCCURRENCE_MODE_MISSING")
                .doesNotContain("invalid-private-mode", "private-search-term", "private-cooccurrence-term");
    }
}
