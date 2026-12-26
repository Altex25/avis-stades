package fr.nomadesduballon.avisstades.photos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import fr.nomadesduballon.avisstades.MutableClock;
import fr.nomadesduballon.avisstades.photos.S3Storage.StoredFile;

/**
 * Search of the files that nobody uses any more, with the storage simulated.
 */
@ExtendWith(MockitoExtension.class)
class PhotoCleanupTests {

	private static final Instant NOW = Instant.parse("2026-12-27T03:15:00Z");

	private static final Instant OLD = NOW.minusSeconds(25 * 3600);

	private final UUID used = UUID.randomUUID();

	private final UUID orphan = UUID.randomUUID();

	@Mock
	S3Storage storage;

	@Captor
	ArgumentCaptor<Collection<String>> erased;

	@Test
	void erasesFilesThatNobodyUses() {
		stored(OLD, name(used, "small"), name(used, "large"), name(orphan, "small"), name(orphan, "large"));

		cleanup(this::usedOnly, keys -> Set.of()).eraseUnused();

		verify(storage).delete(erased.capture());
		assertThat(erased.getValue()).containsExactlyInAnyOrder(name(orphan, "small"), name(orphan, "large"));
	}

	@Test
	void leavesRecentFilesAlone() {
		stored(NOW.minusSeconds(23 * 3600), name(orphan, "small"));

		cleanup(this::usedOnly).eraseUnused();

		verify(storage, never()).delete(anyCollection());
	}

	@Test
	void leavesUnknownFilesAlone() {
		stored(OLD, "logo.svg", "sauvegarde/large.webp");

		cleanup(this::usedOnly).eraseUnused();

		verify(storage, never()).delete(anyCollection());
	}

	@Test
	void erasesNothingWhenUsageIsUnknown() {
		stored(OLD, name(orphan, "small"));

		cleanup(this::usedOnly, keys -> {
			throw new IllegalStateException("Database down");
		}).eraseUnused();
		cleanup().eraseUnused();

		verify(storage, never()).delete(anyCollection());
	}

	@Test
	void survivesAStorageThatDoesNotAnswer() {
		doThrow(new PhotosUnavailableException("down")).when(storage).list(any());

		assertThatNoException().isThrownBy(() -> cleanup(this::usedOnly).eraseUnused());
	}

	private Set<UUID> usedOnly(Collection<UUID> keys) {
		Set<UUID> found = new HashSet<>(keys);
		found.retainAll(Set.of(used));
		return found;
	}

	private PhotoCleanup cleanup(PhotoUsage... usages) {
		return new PhotoCleanup(storage, List.of(usages), new MutableClock(NOW));
	}

	private void stored(Instant modifiedAt, String... names) {
		org.mockito.Mockito.doAnswer(call -> {
			Consumer<List<StoredFile>> pages = call.getArgument(0);
			pages.accept(java.util.Arrays.stream(names).map(name -> new StoredFile(name, modifiedAt)).toList());
			return null;
		}).when(storage).list(any());
	}

	private static String name(UUID key, String size) {
		return key + "/" + size + ".webp";
	}

}
