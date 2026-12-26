package fr.nomadesduballon.avisstades.photos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import fr.nomadesduballon.avisstades.MutableClock;
import fr.nomadesduballon.avisstades.photos.S3Storage.StoredFile;

/**
 * Search of the files that nobody uses any more, with the storage simulated.
 */
@ExtendWith({ MockitoExtension.class, OutputCaptureExtension.class })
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
	void erasesNothingWhenTheDatabaseKnowsNoPhoto(CapturedOutput output) {
		stored(OLD, name(orphan, "small"), name(orphan, "large"));

		cleanup(this::usedOnly, keys -> Set.of()).eraseUnused();

		verify(storage, never()).delete(anyCollection());
		assertThat(output).contains("ERROR").contains("1 of 1 photos are unknown to the database: nothing is erased");
	}

	@Test
	void doesNotTakeARecentFileForAKnownPhoto() {
		stored(List.of(new StoredFile(name(orphan, "small"), OLD), new StoredFile(name(UUID.randomUUID(), "small"), NOW)));

		cleanup(this::usedOnly).eraseUnused();

		verify(storage, never()).delete(anyCollection());
	}

	@Test
	void erasesNothingWhenTooManyPhotosAreUnknown(CapturedOutput output) {
		Set<UUID> known = keys(62);
		stored(OLD, Stream.concat(known.stream(), keys(21).stream()).map(key -> name(key, "small")).toArray(String[]::new));

		cleanup(keys -> known).eraseUnused();

		verify(storage, never()).delete(anyCollection());
		assertThat(output).contains("21 of 83 photos are unknown to the database: nothing is erased");
	}

	@Test
	void erasesAQuarterOfThePhotosAtMost() {
		Set<UUID> known = keys(63);
		stored(OLD, Stream.concat(known.stream(), keys(21).stream()).map(key -> name(key, "small")).toArray(String[]::new));

		cleanup(keys -> known).eraseUnused();

		verify(storage).delete(erased.capture());
		assertThat(erased.getValue()).hasSize(21);
	}

	@Test
	void erasesAFewPhotosWhateverTheirShare() {
		stored(OLD, Stream.concat(Stream.of(used), keys(20).stream()).map(key -> name(key, "small")).toArray(String[]::new));

		cleanup(this::usedOnly).eraseUnused();

		verify(storage).delete(erased.capture());
		assertThat(erased.getValue()).hasSize(20);
	}

	@Test
	void erasesMoreOnceTheLimitIsRaised() {
		stored(OLD, Stream.concat(Stream.of(used), keys(30).stream()).map(key -> name(key, "small")).toArray(String[]::new));

		new PhotoCleanup(storage, List.of(this::usedOnly), new MutableClock(NOW), 30).eraseUnused();

		verify(storage).delete(erased.capture());
		assertThat(erased.getValue()).hasSize(30);
	}

	@Test
	void erasesNothingWhenTheStorageStopsAnsweringHalfway() {
		doAnswer(call -> {
			Consumer<List<StoredFile>> group = call.getArgument(0);
			group.accept(List.of(new StoredFile(name(orphan, "small"), OLD), new StoredFile(name(used, "small"), OLD)));
			throw new PhotosUnavailableException("down");
		}).when(storage).list(any());

		cleanup(this::usedOnly).eraseUnused();

		verify(storage, never()).delete(anyCollection());
	}

	@Test
	void looksAtTheWholeStorageBeforeErasing() {
		stored(List.of(new StoredFile(name(orphan, "small"), OLD)), List.of(new StoredFile(name(used, "small"), NOW)));

		cleanup(this::usedOnly).eraseUnused();

		verify(storage).delete(erased.capture());
		assertThat(erased.getValue()).containsExactly(name(orphan, "small"));
	}

	@Test
	void leavesRecentFilesAlone() {
		stored(NOW.minusSeconds(23 * 3600), name(orphan, "small"), name(used, "small"));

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
		return new PhotoCleanup(storage, List.of(usages), new MutableClock(NOW), 20);
	}

	private void stored(Instant modifiedAt, String... names) {
		stored(Arrays.stream(names).map(name -> new StoredFile(name, modifiedAt)).toList());
	}

	@SafeVarargs
	private void stored(List<StoredFile>... pages) {
		doAnswer(call -> {
			Consumer<List<StoredFile>> group = call.getArgument(0);
			List.of(pages).forEach(group);
			return null;
		}).when(storage).list(any());
	}

	private static Set<UUID> keys(int count) {
		return Stream.generate(UUID::randomUUID).limit(count).collect(Collectors.toSet());
	}

	private static String name(UUID key, String size) {
		return key + "/" + size + ".webp";
	}

}
