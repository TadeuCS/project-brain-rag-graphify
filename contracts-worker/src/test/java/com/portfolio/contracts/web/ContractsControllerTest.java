package com.portfolio.contracts.web;

import com.portfolio.contracts.domain.ContractStatus;
import com.portfolio.contracts.repository.ContractRecordRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static com.portfolio.contracts.TestFixtures.record;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("GET /contracts")
class ContractsControllerTest {

    private ContractRecordRepository repo;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        repo = mock(ContractRecordRepository.class);
        mvc = MockMvcBuilders.standaloneSetup(new ContractsController(repo)).build();
    }

    private void returnPage(int page, int size, long total) {
        Page<?> result = new PageImpl<>(List.of(record(ContractStatus.SENT), record(ContractStatus.PENDING)),
                PageRequest.of(page, size), total);
        when(repo.findAll(any(Pageable.class))).thenReturn((Page) result);
    }

    @Test
    @DisplayName("devolve a página com paginação padrão e só os campos públicos do DTO")
    void shouldReturnPublicFieldsOnly() throws Exception {
        returnPage(0, 20, 2);

        mvc.perform(get("/contracts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items[0].contractNumber").value("CT-001"))
                .andExpect(jsonPath("$.items[0].customerTier").value("ENTERPRISE"))
                .andExpect(jsonPath("$.items[0].status").value("SENT"))
                .andExpect(jsonPath("$.items[0].externalEnvelopeId").value("env-1"))
                .andExpect(jsonPath("$.items[0].updatedAt").exists())
                .andExpect(jsonPath("$.items[1].externalEnvelopeId").doesNotExist())
                .andExpect(jsonPath("$.items[0].id").doesNotExist())
                .andExpect(jsonPath("$.items[0].recipientPhone").doesNotExist())
                .andExpect(jsonPath("$.items[0].s3DocumentKey").doesNotExist())
                .andExpect(jsonPath("$.items[0].provider").doesNotExist());
    }

    @Test
    @DisplayName("ordena por updatedAt decrescente e contractNumber crescente e repassa page e size")
    void shouldOrderDeterministically() throws Exception {
        returnPage(2, 5, 12);

        mvc.perform(get("/contracts?page=2&size=5")).andExpect(status().isOk());

        var captor = ArgumentCaptor.forClass(Pageable.class);
        verify(repo).findAll(captor.capture());
        assertThat(captor.getValue().getPageNumber()).isEqualTo(2);
        assertThat(captor.getValue().getPageSize()).isEqualTo(5);
        assertThat(captor.getValue().getSort()).isEqualTo(
                Sort.by(Sort.Order.desc("updatedAt"), Sort.Order.asc("contractNumber")));
    }

    @Test
    @DisplayName("rejeita page e size fora dos limites com 400 e {error}, sem consultar o banco")
    void shouldRejectOutOfRangeParams() throws Exception {
        for (String query : List.of("page=-1", "size=0", "size=101", "size=abc", "page=x")) {
            mvc.perform(get("/contracts?" + query))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").isString());
        }
        verify(repo, never()).findAll(any(Pageable.class));
    }

    @Test
    @DisplayName("aceita o limite máximo size=100")
    void shouldAcceptMaxSize() throws Exception {
        returnPage(0, 100, 2);
        mvc.perform(get("/contracts?size=100")).andExpect(status().isOk());
    }
}
