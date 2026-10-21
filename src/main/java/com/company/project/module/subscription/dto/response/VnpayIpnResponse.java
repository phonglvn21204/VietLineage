package com.company.project.module.subscription.dto.response;

/** VNPay's case-sensitive IPN acknowledgement field names. */
public record VnpayIpnResponse(String RspCode, String Message) {
}
