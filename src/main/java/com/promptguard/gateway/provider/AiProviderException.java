package com.promptguard.gateway.provider;

/**
 * The upstream AI provider failed (down, timeout, bad key, rate limited...) → HTTP 502 Bad Gateway.
 *
 * <p>502 = "I'm a gateway and the server behind me failed". It tells the client the problem is
 * NOT their request, so retrying later may help.
 *
 * <p>The message must never contain prompt content: it is written to the audit log.
 */
public class AiProviderException extends RuntimeException {

    public AiProviderException(String message, Throwable cause) {
        super(message, cause);   // keep the original exception as the "cause" for debugging logs
    }

    public AiProviderException(String message) {
        super(message);
    }
}
