package es.ugarrio.arqui.user.domain.model;

import es.ugarrio.arqui.user.domain.exception.DomainException;
import java.util.Objects;

public record Address(String street, String city, String zipCode, String country) {
    public Address {
        Objects.requireNonNull(street, "Street cannot be null");
        Objects.requireNonNull(city, "City cannot be null");
        Objects.requireNonNull(zipCode, "ZipCode cannot be null");
        Objects.requireNonNull(country, "Country cannot be null");

        if (street.isBlank() || city.isBlank() || zipCode.isBlank() || country.isBlank()) {
            throw new DomainException("Address fields cannot be blank");
        }
    }
}
