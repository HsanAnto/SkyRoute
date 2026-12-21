package com.skyroute.gateway.contract;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Guards against a validator that accepts everything. */
class OpenApiContractTest {

    @Test
    void acceptsAConformingProblem() {
        assertThat(OpenApiContract.validate(
                        "public-search.yaml",
                        "Problem",
                        "{\"type\":\"/problems/upstream-timeout\",\"title\":\"Upstream timeout\",\"status\":504}"))
                .isEmpty();
    }

    @Test
    void rejectsAProblemWithoutStatusOrWithAWrongType() {
        assertThat(OpenApiContract.validate("public-search.yaml", "Problem", "{\"type\":\"x\",\"title\":\"y\"}"))
                .isNotEmpty();
        assertThat(OpenApiContract.validate(
                        "public-search.yaml", "Problem", "{\"type\":\"x\",\"title\":\"y\",\"status\":\"504\"}"))
                .isNotEmpty();
    }
}
