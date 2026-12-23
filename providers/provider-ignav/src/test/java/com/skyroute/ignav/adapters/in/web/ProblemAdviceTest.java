package com.skyroute.ignav.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.skyroute.ignav.application.FindBookingLink;
import com.skyroute.ignav.application.OfferGone;
import com.skyroute.ignav.application.ProviderFailure;
import com.skyroute.ignav.application.SearchFares;
import com.skyroute.ignav.contract.OpenApiContract;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The error answers no stand-in can cause: those after a real call, and an unexpected error. */
class ProblemAdviceTest {

    private final SearchFares searchFares = mock(SearchFares.class);
    private final FindBookingLink findBookingLink = mock(FindBookingLink.class);
    private final MockMvc web = MockMvcBuilders.standaloneSetup(
                    new ProviderSearchController(searchFares), new BookingLinkController(findBookingLink))
            .setControllerAdvice(new ProblemAdvice())
            .build();

    @Test
    void aFailureAfterARealCallSaysSoOnBothOperations() throws Exception {
        when(searchFares.search(any())).thenReturn(new ProviderFailure(true));
        when(findBookingLink.find(any(), anyInt())).thenReturn(new ProviderFailure(true));

        for (MockHttpServletResponse response : new MockHttpServletResponse[] {search(), link()}) {
            assertThat(response.getStatus()).isEqualTo(502);
            assertThat(OpenApiContract.validate("provider-internal.yaml", "Problem", response.getContentAsString()))
                    .isEmpty();
            JsonNode problem = new JsonMapper().readTree(response.getContentAsString());
            assertThat(problem.path("type").asString()).isEqualTo("/problems/provider-error");
            assertThat(problem.path("realCall").booleanValue()).isTrue();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aForgottenOfferSaysWhetherTheRealIgnavWasAsked(boolean realCall) throws Exception {
        when(findBookingLink.find(any(), anyInt())).thenReturn(new OfferGone(realCall));

        MockHttpServletResponse response = link();

        assertThat(response.getStatus()).isEqualTo(410);
        assertThat(OpenApiContract.validate("provider-internal.yaml", "Problem", response.getContentAsString()))
                .isEmpty();
        assertThat(new JsonMapper().readTree(response.getContentAsString()).has("realCall"))
                .isEqualTo(realCall);
    }

    @Test
    void anUnexpectedErrorIs500WithoutItsText() throws Exception {
        when(findBookingLink.find(any(), anyInt())).thenThrow(new IllegalStateException("marker-text"));

        MockHttpServletResponse response = link();

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentAsString()).contains("Internal error").doesNotContain("marker", "Exception");
    }

    private MockHttpServletResponse search() throws Exception {
        return post("/internal/v1/offers/search", """
                {"origin":"BOG","destination":"MAD","departureDate":"2027-01-20",\
                "passengers":{"adults":1},"cabin":"ECONOMY"}""");
    }

    private MockHttpServletResponse link() throws Exception {
        return post("/internal/v1/offers/booking-link", "{\"bookingToken\":\"t\",\"slices\":1}");
    }

    private MockHttpServletResponse post(String path, String body) throws Exception {
        return web.perform(MockMvcRequestBuilders.post(path)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn()
                .getResponse();
    }
}
