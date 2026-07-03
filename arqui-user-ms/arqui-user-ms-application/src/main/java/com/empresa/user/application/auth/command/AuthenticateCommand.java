package com.empresa.user.application.auth.command;

public record AuthenticateCommand(String email, String rawPassword) {
}
