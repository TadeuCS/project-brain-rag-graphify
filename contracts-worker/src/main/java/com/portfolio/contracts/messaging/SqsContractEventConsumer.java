package com.portfolio.contracts.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.portfolio.contracts.config.ContractsProperties;
import com.portfolio.contracts.domain.ContractEvent;
import com.portfolio.contracts.service.ContractInProgressException;
import com.portfolio.contracts.service.ContractLockedException;
import com.portfolio.contracts.service.ContractProcessor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest;
import software.amazon.awssdk.services.sqs.model.Message;
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName;
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

@Component
public class SqsContractEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(SqsContractEventConsumer.class);

    private final SqsClient sqs;
    private final ObjectMapper mapper;
    private final ContractProcessor processor;
    private final ContractsProperties.Aws aws;

    public SqsContractEventConsumer(SqsClient sqs, ObjectMapper mapper, ContractProcessor processor,
                                    ContractsProperties props) {
        this.sqs = sqs;
        this.mapper = mapper;
        this.processor = processor;
        this.aws = props.aws();
    }

    @Scheduled(fixedDelayString = "${contracts.sqs.poll-delay-ms:1000}")
    public void poll() {
        try {
            pollOnce();
        } catch (RuntimeException e) {
            log.error("SQS poll failed", e);
        }
    }

    public void pollOnce() {
        var response = sqs.receiveMessage(ReceiveMessageRequest.builder()
                .queueUrl(aws.sqsQueueUrl())
                .maxNumberOfMessages(10)
                .waitTimeSeconds(aws.waitTimeSeconds())
                .messageSystemAttributeNames(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT)
                .build());
        for (Message message : response.messages()) {
            try {
                handle(message);
            } catch (RuntimeException e) {
                // e.g. the DLQ send failed: the message stays in the queue and one bad message must not abort the batch
                log.error("Could not finish handling message {} ({})", message.messageId(), e.getClass().getSimpleName());
            }
        }
    }

    private void handle(Message message) {
        ContractEvent event;
        try {
            event = mapper.readValue(message.body(), ContractEvent.class);
        } catch (JsonProcessingException e) {
            log.warn("Malformed message {}, sending to DLQ", message.messageId());
            deadLetter(message);
            return;
        }
        try {
            processor.process(event);
            delete(message);
        } catch (ContractLockedException | ContractInProgressException busy) {
            // another worker owns the contract: not a processing failure, so it never marks FAILED
            if (receiveCount(message) >= aws.maxReceiveCount()) {
                log.error("Event {} still busy after {} deliveries, sending to DLQ without failing the contract",
                        event.idempotencyKey(), aws.maxReceiveCount());
                deadLetter(message);
            } else {
                log.warn("Event {} is busy, will be redelivered", event.idempotencyKey());
            }
        } catch (RuntimeException e) {
            if (receiveCount(message) >= aws.maxReceiveCount()) {
                log.error("Event {} exhausted {} deliveries, sending to DLQ", event.idempotencyKey(),
                        aws.maxReceiveCount(), e);
                processor.handleExhausted(event);
                deadLetter(message);
            } else {
                // message stays in flight and is redelivered after the visibility timeout
                log.warn("Event {} failed, will be redelivered", event.idempotencyKey(), e);
            }
        }
    }

    private void deadLetter(Message message) {
        sqs.sendMessage(SendMessageRequest.builder().queueUrl(aws.dlqUrl()).messageBody(message.body()).build());
        delete(message);
    }

    private void delete(Message message) {
        sqs.deleteMessage(DeleteMessageRequest.builder()
                .queueUrl(aws.sqsQueueUrl()).receiptHandle(message.receiptHandle()).build());
    }

    private static int receiveCount(Message message) {
        String value = message.attributes().get(MessageSystemAttributeName.APPROXIMATE_RECEIVE_COUNT);
        return value == null ? 1 : Integer.parseInt(value);
    }
}
