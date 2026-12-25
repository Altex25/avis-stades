package fr.nomadesduballon.avisstades.notifications;

import fr.nomadesduballon.avisstades.moderation.ReportReason;

/**
 * French names of the reasons of a report, inside a sentence.
 */
final class ReasonNames {

	private ReasonNames() {
	}

	static String of(ReportReason reason) {
		return switch (reason) {
			case FAKE -> "faux avis";
			case OFFENSIVE -> "propos injurieux";
			case OFF_TOPIC -> "hors sujet";
			case PERSONAL_DATA -> "données personnelles";
			case OTHER -> "autre";
		};
	}

}
