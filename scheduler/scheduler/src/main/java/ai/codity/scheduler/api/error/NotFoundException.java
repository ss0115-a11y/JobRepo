package ai.codity.scheduler.api.error;

public class NotFoundException extends RuntimeException {
    public NotFoundException(String message) { super(message); }
}
