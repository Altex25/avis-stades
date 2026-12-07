package fr.nomadesduballon.avisstades.users;

/**
 * Published when someone registers with an e-mail address that already has an account, so that its owner is
 * informed while the registration page answers as for a new address.
 *
 * @param pseudo pseudo of the existing account
 * @param email address of the existing account
 */
public record RegistrationAttemptedWithExistingEmail(String pseudo, String email) {
}
