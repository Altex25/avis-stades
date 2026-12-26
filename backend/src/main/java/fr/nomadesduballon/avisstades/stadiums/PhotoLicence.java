package fr.nomadesduballon.avisstades.stadiums;

/**
 * Right to publish a stadium photo. Licences that forbid changes or commercial uses are left out: a banner cuts the
 * photo, and the second notion is too vague to rely on.
 */
enum PhotoLicence {

	/**
	 * The photo belongs to the association.
	 */
	ASSOCIATION(false),

	/**
	 * The author agreed.
	 */
	PERMISSION(false),

	PUBLIC_DOMAIN(true), CC0(true), CC_BY_2_0(true), CC_BY_3_0(true), CC_BY_4_0(true), CC_BY_SA_2_0(true),
	CC_BY_SA_3_0(true), CC_BY_SA_4_0(true);

	private final boolean sourceRequired;

	PhotoLicence(boolean sourceRequired) {
		this.sourceRequired = sourceRequired;
	}

	/**
	 * Whether the page where the photo was found must be given.
	 */
	boolean isSourceRequired() {
		return sourceRequired;
	}

}
