package com.fundanalysis.application.port;

/**
 * 短信服务端口接口
 * <p>定义短信验证码的发送与验证能力，作为应用层对外部短信服务的抽象端口</p>
 */
public interface SmsServicePort {

    boolean sendVerificationCode(String phone, String code);

    boolean verifyCode(String phone, String code);
}
