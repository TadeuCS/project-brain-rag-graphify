package com.portfolio.contracts.config;

import static com.portfolio.contracts.TestFixtures.props;

final class TestPropsHolder {

    private TestPropsHolder() {
    }

    static ContractsProperties base() {
        return props();
    }

    static ContractsProperties withProviderUrl(String url, int connectMs, int readMs) {
        var p = props();
        return new ContractsProperties(p.aws(), new ContractsProperties.Provider(url, connectMs, readMs),
                p.evolutionApi(), p.idempotency(), p.reconciler(), p.webhook(), p.retry(), p.lock(),
                p.signatureTtlDays());
    }
}
