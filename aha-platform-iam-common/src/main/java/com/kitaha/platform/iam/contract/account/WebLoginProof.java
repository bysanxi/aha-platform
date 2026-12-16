package com.kitaha.platform.iam.contract.account;

/** Confidential, single-operation retry proof and optional current browser credential. */
public record WebLoginProof(String operationSecret, String previousToken) {
    @Override public String toString() { return "[redacted web login]"; }
}
