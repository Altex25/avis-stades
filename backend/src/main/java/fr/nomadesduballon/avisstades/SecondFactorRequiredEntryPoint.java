package fr.nomadesduballon.avisstades;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;

/**
 * Answers a moderator or an administrator whose session lacks the one-time code with a problem detail the PWA
 * recognises, instead of the redirection to a sign-in page that Spring Security makes by default.
 */
class SecondFactorRequiredEntryPoint implements AuthenticationEntryPoint {

	private static final Logger LOGGER = LoggerFactory.getLogger(SecondFactorRequiredEntryPoint.class);

	private static final String BODY = """
			{"type":"about:blank","title":"Unauthorized","status":401,\
			"detail":"Confirm the session with a one-time code","code":"second-factor-required"}""";

	@Override
	public void commence(HttpServletRequest request, HttpServletResponse response,
			AuthenticationException exception) throws IOException {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		String accountName = sanitizeForLog(authentication == null ? "unknown" : authentication.getName());
		String requestUri = sanitizeForLog(request.getRequestURI());
		String remoteAddress = sanitizeForLog(request.getRemoteAddr());
		LOGGER.info("Second factor required for account {} on {} from {}",
				accountName, requestUri, remoteAddress);
		response.setStatus(HttpStatus.UNAUTHORIZED.value());
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		response.getWriter().write(BODY);
	}

	private static String sanitizeForLog(String value) {
		if (value == null) {
			return "null";
		}
		return value.replace('\r', '_').replace('\n', '_').replaceAll("\\p{Cntrl}", "_");
	}

}
