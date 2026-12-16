package com.portfolio.contracts.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.portfolio.contracts.domain.ContractStatus;
import com.portfolio.contracts.service.ContractInProgressException;
import com.portfolio.contracts.service.ContractProcessor;
import com.portfolio.contracts.service.ProcessingOutcome;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

import java.util.Map;

import static com.portfolio.contracts.TestFixtures.event;
import static com.portfolio.contracts.TestFixtures.props;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Consumidor SQS de eventos de contrato")
class SqsContractEventConsumerTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private SqsClient sqs;
    private ContractProcessor processor;
    private SqsContractEventConsumer consumer;

    @BeforeEach
    void setUp() {
        sqs = mock(SqsClient.class);
        processor = mock(ContractProcessor.class);
        consumer = new SqsContractEventConsumer(sqs, mapper, processor, props());
    }

    private Message message(String body, int receiveCount) {
        return Message.builder().messageId("m1").receiptHandle("rh1").body(body)
                .attributes(Map.of(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT, String.valueOf(receiveCount)))
                .build();
    }

    private void deliver(Message m) {
        when(sqs.receiveMessage(any(ReceiveMessageRequest.class)))
                .thenReturn(ReceiveMessageResponse.builder().messages(m).build());
    }

    private String body() throws Exception {
        return mapper.writeValueAsString(event());
    }

    @Test
    @DisplayName("sucesso: processa e apaga a mensagem")
    void shouldDeleteAfterSuccess() throws Exception {
        deliver(message(body(), 1));
        when(processor.process(any())).thenReturn(new ProcessingOutcome(ContractStatus.SENT, false));

        consumer.pollOnce();

        verify(processor).process(event());
        verify(sqs).deleteMessage(DeleteMessageRequest.builder().queueUrl("http://q/main").receiptHandle("rh1").build());
    }

    @Test
    @DisplayName("falha antes do limite: não apaga e não envia para a DLQ")
    void shouldKeepMessageOnFailureBelowLimit() throws Exception {
        deliver(message(body(), 2));
        doThrow(new IllegalStateException("boom")).when(processor).process(any());

        consumer.pollOnce();

        verify(sqs, never()).deleteMessage(any(DeleteMessageRequest.class));
        verify(sqs, never()).sendMessage(any(SendMessageRequest.class));
        verify(processor, never()).handleExhausted(any());
    }

    @Test
    @DisplayName("em processamento por outro worker: mantém a mensagem na fila")
    void shouldKeepMessageWhenInProgress() throws Exception {
        deliver(message(body(), 1));
        doThrow(new ContractInProgressException("idem-1")).when(processor).process(any());

        consumer.pollOnce();

        verify(sqs, never()).deleteMessage(any(DeleteMessageRequest.class));
    }

    @Test
    @DisplayName("falha na N-ésima entrega: marca FAILED, envia para a DLQ e apaga")
    void shouldSendToDlqWhenReceiveCountReachesMax() throws Exception {
        String body = body();
        deliver(message(body, 3));
        doThrow(new IllegalStateException("boom")).when(processor).process(any());

        consumer.pollOnce();

        verify(processor).handleExhausted(event());
        verify(sqs).sendMessage(SendMessageRequest.builder().queueUrl("http://q/dlq").messageBody(body).build());
        verify(sqs).deleteMessage(DeleteMessageRequest.builder().queueUrl("http://q/main").receiptHandle("rh1").build());
    }

    @Test
    @DisplayName("mensagem malformada vai direto para a DLQ")
    void shouldSendMalformedToDlq() {
        deliver(message("{not json", 1));

        consumer.pollOnce();

        verify(processor, never()).process(any());
        verify(sqs).sendMessage(SendMessageRequest.builder().queueUrl("http://q/dlq").messageBody("{not json").build());
        verify(sqs).deleteMessage(any(DeleteMessageRequest.class));
    }

    @Test
    @DisplayName("sem atributo de contagem trata como primeira entrega")
    void shouldTreatMissingCountAsFirstDelivery() throws Exception {
        deliver(Message.builder().receiptHandle("rh1").body(body()).build());
        doThrow(new IllegalStateException("boom")).when(processor).process(any());

        consumer.pollOnce();

        verify(sqs, never()).sendMessage(any(SendMessageRequest.class));
    }

    @Test
    @DisplayName("poll agendado engole erros do SQS")
    void shouldSwallowSqsErrorsInScheduledPoll() {
        when(sqs.receiveMessage(any(ReceiveMessageRequest.class))).thenThrow(new IllegalStateException("sqs down"));
        consumer.poll();
    }
}
