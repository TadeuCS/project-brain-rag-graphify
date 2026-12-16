package com.portfolio.contracts.provider;

public interface SignatureProviderClient {

    /** Creates a signature envelope and returns the provider envelope id. */
    String createEnvelope(EnvelopeRequest request);

    /** Returns the raw provider status of an envelope (e.g. SENT, SIGNED). */
    String getEnvelopeStatus(String provider, String envelopeId);

    record EnvelopeRequest(String provider, String contractNumber, String documentKey, String recipientPhone) {
    }
}
