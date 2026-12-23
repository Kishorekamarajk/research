package gov.ssm.auth.service;

public class MobileAlreadyRegisteredException extends RuntimeException {

    public MobileAlreadyRegisteredException() {
        super("This mobile number is already registered.");
    }
}
