package com.company.project.module.auth.service;


/**
 * Mock this boundary in local/unit/integration tests; do not call Google.
 */
public interface GoogleIdTokenVerifierPort {
    GoogleIdentity verify(String idToken);
}

