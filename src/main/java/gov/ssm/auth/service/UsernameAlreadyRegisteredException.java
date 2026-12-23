package gov.ssm.auth.service;

public class UsernameAlreadyRegisteredException extends RuntimeException {

    public UsernameAlreadyRegisteredException() {
        super("This username is already taken.");
    }
}
