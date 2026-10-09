package com.company.project.module.familytree.exception;

import com.company.project.common.exception.BusinessException;

import org.springframework.http.HttpStatus;

/** Business failures owned by familytree, retaining the shared API error contract. */
public class GenealogyException extends BusinessException {
    public GenealogyException(String errorCode, String message, HttpStatus httpStatus) {
        super(errorCode, message, httpStatus);
    }
}
