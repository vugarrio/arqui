package es.ugarrio.arqui.user.application.auth.command;

public record AuthenticateCommand(String email, String rawPassword) {
}
