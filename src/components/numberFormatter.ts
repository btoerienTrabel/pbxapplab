/**
 * Country-specific grouping rules for local numbers (after country code + leading 0).
 * Each entry defines how to chunk the local digits.
 * e.g. [2, 3, 4] means "XX XXX XXXX"
 */
const COUNTRY_RULES: Record<string, { groups: number[] }> = {
	"27": { groups: [2, 3, 4] }, // South Africa: 083 647 7457 → 83 647 7457
	"1": { groups: [3, 3, 4] }, // US/Canada:    650 555 6789
	"44": { groups: [4, 3, 4] }, // UK:           0700 123 4567 → 700 123 4567 (approx)
	"61": { groups: [1, 4, 4] }, // Australia:    04xx xxx xxx
	"49": { groups: [3, 4, 4] }, // Germany
	"33": { groups: [2, 2, 2, 2] }, // France:       xx xx xx xx
	"39": { groups: [3, 3, 4] }, // Italy
	"31": { groups: [2, 3, 4] }, // Netherlands
	"34": { groups: [3, 3, 3] }, // Spain
	"55": { groups: [2, 4, 4] }, // Brazil
	"91": { groups: [5, 5] }, // India
	"86": { groups: [3, 4, 4] }, // China
	"81": { groups: [2, 4, 4] }, // Japan
};

const DEFAULT_COUNTRY_CODE = "27";

/**
 * Groups a string of digits according to the provided chunk sizes.
 * Any remaining digits after all groups are exhausted are appended as a final group.
 */
function groupDigits(digits: string, groups: number[]): string {
	const parts: string[] = [];
	let i = 0;

	for (const size of groups) {
		if (i >= digits.length) break;
		parts.push(digits.slice(i, i + size));
		i += size;
	}

	// Append any remaining digits (handles numbers longer than expected)
	if (i < digits.length) {
		parts.push(digits.slice(i));
	}

	return parts.join(" ");
}

/**
 * Attempts to match a known country code (longest match first) from the start
 * of a digit string. Returns the matched code and remaining digits, or null.
 */
function extractCountryCode(digits: string): { countryCode: string; localDigits: string } | null {
	// Try longest country codes first (up to 3 digits)
	for (let len = 3; len >= 1; len--) {
		const candidate = digits.slice(0, len);
		if (COUNTRY_RULES[candidate]) {
			return { countryCode: candidate, localDigits: digits.slice(len) };
		}
	}
	return null;
}

/**
 * Formats a phone number into international display format.
 *
 * Rules:
 * - If the number starts with +, the country code is extracted from the digits.
 * - If the number starts with 0, the default country code (+27) is assumed and
 *   the leading 0 is dropped.
 * - The formatted result is: +{countryCode} (0) {grouped local number}
 *
 * @param raw   The raw phone number string (e.g. "+16505556789", "0836477457")
 * @param defaultCode  Override the default country code (defaults to "27")
 * @returns     Formatted string, or the original input if it cannot be parsed.
 *
 * @example
 * formatInternationalPhone("+16505556789")  // "+1 (0) 650 555 6789"
 * formatInternationalPhone("+27836477457")  // "+27 (0) 83 647 7457"
 * formatInternationalPhone("0836477457")    // "+27 (0) 83 647 7457"
 */
export function formatInternationalPhone(raw: string, defaultCode: string = DEFAULT_COUNTRY_CODE): string {
	if (!raw) return raw;

	const trimmed = raw.trim();
	let countryCode: string;
	let localDigits: string;

	if (trimmed.startsWith("+")) {
		// International format: strip + and extract country code
		const digits = trimmed.slice(1).replace(/\D/g, "");
		const extracted = extractCountryCode(digits);

		if (!extracted) {
			// Unknown country code — return cleaned but unformatted
			return `+${digits}`;
		}

		countryCode = extracted.countryCode;
		localDigits = extracted.localDigits;
	} else {
		// Local format: assume default country code, strip leading 0
		const digits = trimmed.replace(/\D/g, "");
		countryCode = defaultCode;
		localDigits = digits.startsWith("0") ? digits.slice(1) : digits;
	}

	const rule = COUNTRY_RULES[countryCode] ?? { groups: [3, 3, 4] };
	const grouped = groupDigits(localDigits, rule.groups);

	return `+${countryCode} (0) ${grouped}`;
}
