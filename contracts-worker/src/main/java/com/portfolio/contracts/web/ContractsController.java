package com.portfolio.contracts.web;

import com.portfolio.contracts.repository.ContractRecordRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.List;
import java.util.Map;

@RestController
public class ContractsController {

    static final int MAX_SIZE = 100;
    private static final Sort ORDER = Sort.by(Sort.Order.desc("updatedAt"), Sort.Order.asc("contractNumber"));

    public record ContractPage(List<ContractSummary> items, int page, int size, long totalElements) {
    }

    private final ContractRecordRepository repository;

    public ContractsController(ContractRecordRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/contracts")
    public ResponseEntity<Object> list(@RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "20") int size) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            return bad("page must be >= 0 and size between 1 and " + MAX_SIZE);
        }
        var result = repository.findAll(PageRequest.of(page, size, ORDER));
        return ResponseEntity.ok(new ContractPage(
                result.getContent().stream().map(ContractSummary::from).toList(), page, size, result.getTotalElements()));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Object> notANumber() {
        return bad("page and size must be integers");
    }

    private static ResponseEntity<Object> bad(String message) {
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }
}
