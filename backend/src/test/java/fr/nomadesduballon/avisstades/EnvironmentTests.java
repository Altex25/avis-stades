package fr.nomadesduballon.avisstades;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

class EnvironmentTests {

	@Nested
	@Import(TestcontainersConfiguration.class)
	@SpringBootTest
	@AutoConfigureMockMvc
	class Production {

		@Autowired
		MockMvcTester mvc;

		@Test
		void hasNoEnvironmentNameAndLetsSearchEnginesIndex() {
			assertThat(mvc.get().uri("/api/environment")).hasStatusOk()
				.doesNotContainHeader("X-Robots-Tag")
				.bodyJson()
				.isEqualTo("{\"name\":null}");
		}

	}

	@Nested
	@Import(TestcontainersConfiguration.class)
	@SpringBootTest(properties = { "app.environment.name=recette", "app.environment.no-index=true" })
	@AutoConfigureMockMvc
	class Recette {

		@Autowired
		MockMvcTester mvc;

		@Test
		void namesTheEnvironmentAndAsksSearchEnginesNotToIndex() {
			assertThat(mvc.get().uri("/api/environment")).hasStatusOk()
				.hasHeader("X-Robots-Tag", "noindex, nofollow")
				.bodyJson()
				.isEqualTo("{\"name\":\"recette\"}");
			assertThat(mvc.get().uri("/")).hasHeader("X-Robots-Tag", "noindex, nofollow");
		}

	}

}
