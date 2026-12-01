package zapsdtest.simpletest.apsd.classes.extended;

import static org.junit.jupiter.api.Assertions.*;
import static zapsdtest.simpletest.apsd.classes.extended.Helpers.*;

import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import apsd.classes.containers.collections.abstractcollections.WOrderedSet;
import apsd.classes.containers.collections.abstractcollections.WSet;
import apsd.classes.containers.collections.concretecollections.LLList;
import apsd.classes.containers.collections.concretecollections.LLSortedChain;
import apsd.classes.containers.collections.concretecollections.VList;
import apsd.classes.containers.collections.concretecollections.VSortedChain;
import apsd.classes.containers.deqs.WQueue;
import apsd.classes.containers.deqs.WStack;
import apsd.classes.containers.sequences.CircularVector;
import apsd.classes.containers.sequences.DynCircularVector;
import apsd.classes.containers.sequences.DynVector;
import apsd.classes.containers.sequences.Vector;
import apsd.classes.utilities.MutableNatural;
import apsd.classes.utilities.Natural;
import apsd.interfaces.containers.base.TraversableContainer;
import apsd.interfaces.containers.collections.Collection;
import apsd.interfaces.containers.collections.Set;
import apsd.interfaces.containers.collections.ordered.OrderedSet;
import apsd.interfaces.containers.collections.ordered.SortedChain;
import apsd.interfaces.containers.iterators.MutableBackwardIterator;
import apsd.interfaces.containers.iterators.MutableForwardIterator;

/**
 * Copertura estesa sui casi residui: sotto-intervalli circolari post-wraparound,
 * ricerche posizionali con duplicati, intersezione SortedChain vs Collection generica,
 * WSet con elementi null, Deq edge cases e MutableNatural/Natural.
 */
@DisplayName("Maximal coverage - residual edge cases across all structures")
public class MaximalCoverageExtendedTest {

  /* ====================================================================== */
  /* 1. Vettori circolari e dinamici: sotto-intervalli e realloc post-wrap  */
  /* ====================================================================== */

  @Nested
  @DisplayName("Vectors: sub-range shifts and realloc after wrap-around")
  class VectorResidualTests {

    @Test
    void circularVectorSubRangeShiftsAfterWrapAround() {
      CircularVector<Integer> cv = new CircularVector<>(N(6));
      for (int i = 0; i < 6; i++) cv.SetAt(i, N(i));
      // Avanza start oltre la meta dell'array
      cv.ShiftLeft(N(0), N(4));
      cv.SetAt(6, N(2));
      cv.SetAt(7, N(3));
      cv.SetAt(8, N(4));
      cv.SetAt(9, N(5));
      assertEquals(list(4, 5, 6, 7, 8, 9), toList(cv));

      // ShiftLeft su sotto-intervallo [1, 5) di 2 posizioni
      cv.ShiftLeft(N(1), N(5), N(2));
      // i=1 -> d=-1 (scartato? no, d>=0: i=2->0, i=3->1, i=4->2, poi [3,5)->null)
      assertEquals(list(6, 7, 8, null, null, 9), toList(cv));

      // Ripristina e testa ShiftRight su sotto-intervallo [1, 5) di 2 posizioni
      for (int i = 0; i < 6; i++) cv.SetAt(i * 10, N(i));
      cv.ShiftRight(N(1), N(5), N(2));
      assertEquals(list(0, null, null, 10, 20, 30), toList(cv));

      // Intervallo vuoto o degenerato: nessun effetto
      cv.ShiftLeft(N(3), N(3), N(2));
      cv.ShiftRight(N(4), N(2), N(2));
      assertEquals(list(0, null, null, 10, 20, 30), toList(cv));

      // SubSequence dopo wrap-around
      var sub = cv.SubSequence(N(2), N(5));
      assertEquals(list(null, 10, 20, 30), toList(sub));
    }

    @Test
    void dynVectorsReallocSmallerThanSizeTruncatesCleanly() {
      for (var v : List.<apsd.interfaces.containers.sequences.DynVector<?, Integer>>of(
          new DynVector<Integer>(), new DynCircularVector<Integer>())) {
        for (int i = 0; i < 10; i++) v.InsertLast(i);
        // Crea wrap-around sul circolare prima di Realloc
        assertEquals(0, v.FirstNRemove());
        assertEquals(1, v.FirstNRemove());
        v.InsertLast(10);
        v.InsertLast(11);
        assertEquals(list(2, 3, 4, 5, 6, 7, 8, 9, 10, 11), toList(v));

        v.Realloc(N(4));
        assertEquals(N(4), v.Size());
        assertEquals(N(4), v.Capacity());
        assertEquals(list(2, 3, 4, 5), toList(v));
        assertEquals(list(5, 4, 3, 2), toListBackward(v));

        // SubSequence post-wrap e post-realloc
        assertEquals(list(3, 4), toList(v.SubSequence(N(1), N(2))));

        // Torna a crescere e verifica riusabilita
        v.InsertFirst(1);
        v.InsertLast(6);
        assertEquals(list(1, 2, 3, 4, 5, 6), toList(v));
      }
    }

    @Test
    void vectorIteratorsResetAndSetCurrentBoundaryChecks() {
      Vector<Integer> v = new Vector<>(N(3));
      v.SetAt(10, N(0));
      v.SetAt(20, N(1));
      v.SetAt(30, N(2));

      MutableForwardIterator<Integer> fit = v.FIterator();
      MutableBackwardIterator<Integer> bit = v.BIterator();
      fit.Next(3);
      bit.Prev(3);
      assertFalse(fit.IsValid());
      assertFalse(bit.IsValid());
      assertThrows(IndexOutOfBoundsException.class, () -> fit.SetCurrent(99));
      assertThrows(IndexOutOfBoundsException.class, () -> bit.SetCurrent(99));
      assertThrows(IndexOutOfBoundsException.class, fit::DataNNext);
      assertThrows(IndexOutOfBoundsException.class, bit::DataNPrev);

      fit.Reset();
      bit.Reset();
      assertTrue(fit.IsValid());
      assertTrue(bit.IsValid());
      fit.SetCurrent(100);
      bit.SetCurrent(300);
      assertEquals(list(100, 20, 300), toList(v));

      // Anche su DynCircularVector dopo Shrink/Expand Reset funziona sulla nuova size
      DynCircularVector<Integer> dcv = new DynCircularVector<>();
      dcv.InsertLast(1);
      dcv.InsertLast(2);
      MutableBackwardIterator<Integer> dbit = dcv.BIterator();
      dcv.InsertLast(3);
      dbit.Reset();
      assertEquals(3, dbit.GetCurrent());
    }
  }

  /* ====================================================================== */
  /* 2. Liste: mutazioni iteratori, Filter selettivi, bulk con null         */
  /* ====================================================================== */

  static Stream<Arguments> listFactories() {
    return Stream.of(
      Arguments.of("VList", (java.util.function.Supplier<apsd.interfaces.containers.collections.List<?, Integer>>) VList::new),
      Arguments.of("LLList", (java.util.function.Supplier<apsd.interfaces.containers.collections.List<?, Integer>>) LLList::new));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("listFactories")
  void listsIteratorEndAndSelectiveFilterKeepTailIntact(String name,
      java.util.function.Supplier<apsd.interfaces.containers.collections.List<?, Integer>> f) {
    var empty = f.get();
    assertThrows(IndexOutOfBoundsException.class, () -> empty.FIterator().SetCurrent(1));
    assertThrows(IndexOutOfBoundsException.class, () -> empty.BIterator().SetCurrent(1));

    var l = f.get();
    for (int i = 1; i <= 6; i++) l.InsertLast(i);
    // Rimuove solo la testa
    assertTrue(l.Filter(x -> x > 1));
    assertEquals(list(2, 3, 4, 5, 6), toList(l));
    assertEquals(2, l.GetFirst());
    assertEquals(6, l.GetLast());

    // Rimuove solo la coda
    assertTrue(l.Filter(x -> x < 6));
    assertEquals(list(2, 3, 4, 5), toList(l));
    assertEquals(5, l.GetLast());
    l.InsertLast(99);
    assertEquals(99, l.GetLast());

    // Rimuove elementi alternati compresa la nuova coda
    assertTrue(l.Filter(x -> x % 2 == 0));
    assertEquals(list(2, 4), toList(l));
    assertEquals(4, l.GetLast());
    assertEquals(list(4, 2), toListBackward(l));

    // Bulk con null
    var withNulls = f.get();
    withNulls.InsertLast(null);
    withNulls.InsertLast(7);
    withNulls.InsertLast(null);
    assertTrue(l.AllInserted(withNulls));
    assertEquals(N(2), l.Multiplicity(null));
    assertTrue(l.AllRemoved(withNulls));
    assertEquals(list(2, 4), toList(l));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("listFactories")
  void listSubSequenceSingleAndOutOfBounds(String name,
      java.util.function.Supplier<apsd.interfaces.containers.collections.List<?, Integer>> f) {
    var l = f.get();
    l.InsertLast(42);
    assertEquals(list(42), toList(l.SubSequence(N(0), N(0))));
    assertTrue(l.SubSequence(N(1), N(5)).IsEmpty());
    assertThrows(NullPointerException.class, () -> l.SubSequence(null, N(0)));
    assertThrows(NullPointerException.class, () -> l.SubSequence(N(0), null));
  }

  /* ====================================================================== */
  /* 3. SortedChain: duplicati su Search/Pred/Succ e Intersection generica  */
  /* ====================================================================== */

  static Stream<Arguments> sortedChains() {
    return Stream.of(
      Arguments.of("VSortedChain", (java.util.function.Supplier<SortedChain<?, Integer>>) VSortedChain::new),
      Arguments.of("LLSortedChain", (java.util.function.Supplier<SortedChain<?, Integer>>) LLSortedChain::new));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("sortedChains")
  void sortedChainPositionalSearchesWithManyDuplicates(String name,
      java.util.function.Supplier<SortedChain<?, Integer>> f) {
    SortedChain<?, Integer> c = f.get();
    for (int x : new int[] {1, 1, 3, 3, 3, 5, 5, 8}) c.Insert(x);
    // Search -> prima occorrenza
    assertEquals(N(0), c.Search(1));
    assertEquals(N(2), c.Search(3));
    assertEquals(N(5), c.Search(5));
    assertEquals(N(7), c.Search(8));
    assertNull(c.Search(4));

    // SearchPredecessor -> ultima occorrenza dell'elemento strettamente minore
    assertNull(c.SearchPredecessor(1));
    assertEquals(N(1), c.SearchPredecessor(3));
    assertEquals(N(4), c.SearchPredecessor(4));
    assertEquals(N(4), c.SearchPredecessor(5));
    assertEquals(N(6), c.SearchPredecessor(8));
    assertEquals(N(7), c.SearchPredecessor(99));

    // SearchSuccessor -> prima occorrenza dell'elemento strettamente maggiore
    assertEquals(N(0), c.SearchSuccessor(0));
    assertEquals(N(2), c.SearchSuccessor(1));
    assertEquals(N(5), c.SearchSuccessor(3));
    assertEquals(N(5), c.SearchSuccessor(4));
    assertEquals(N(7), c.SearchSuccessor(5));
    assertNull(c.SearchSuccessor(8));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("sortedChains")
  void sortedChainPredSuccRemovalsWithDuplicates(String name,
      java.util.function.Supplier<SortedChain<?, Integer>> f) {
    SortedChain<?, Integer> c = f.get();
    for (int x : new int[] {1, 1, 3, 3, 5, 5}) c.Insert(x);

    // Rimuove una sola occorrenza del predecessore (3) e una del successore (5)
    assertEquals(3, c.PredecessorNRemove(5));
    assertEquals(list(1, 1, 3, 5, 5), toList(c));
    assertEquals(5, c.SuccessorNRemove(3));
    assertEquals(list(1, 1, 3, 5), toList(c));

    // PredecessorNRemove su valore oltre il massimo rimuove il massimo (5)
    assertEquals(5, c.PredecessorNRemove(100));
    assertEquals(list(1, 1, 3), toList(c));
    assertEquals(3, c.GetLast());

    // SuccessorNRemove sotto il minimo rimuove il minimo (1)
    assertEquals(1, c.SuccessorNRemove(-10));
    assertEquals(list(1, 3), toList(c));
    assertEquals(1, c.GetFirst());

    // Rimozione per posizione su testa e coda fino a vuoto
    assertEquals(1, c.FirstNRemove());
    assertEquals(3, c.Min());
    assertEquals(3, c.Max());
    c.RemoveLast();
    assertTrue(c.IsEmpty());
    assertNull(c.Min());
    assertNull(c.Max());
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("sortedChains")
  void sortedChainSetOpsWithGenericCollectionHavingDuplicates(String name,
      java.util.function.Supplier<SortedChain<?, Integer>> f) {
    SortedChain<?, Integer> c = f.get();
    for (int x : new int[] {1, 1, 1, 2, 3, 3, 5}) c.Insert(x);

    Collection<?, Integer> col = new LLList<>();
    for (int x : new int[] {1, 1, 3, 3, 3, 4}) col.Insert(x);

    // Intersection(Collection): molteplicita minima per ciascun elemento
    c.Intersection(col);
    assertEquals(list(1, 1, 3, 3), toList(c));

    // Union(Collection) con duplicati in col: inserisce solo i valori assenti
    c.Union(col);
    assertEquals(list(1, 1, 3, 3, 4), toList(c));

    // Difference(Collection): rimuove una occorrenza per ogni occorrenza in col
    c.Difference(col);
    assertTrue(c.IsEmpty());
  }

  @Test
  void llSortedChainCopyConstructorPreservesOrderDuplicatesAndIndependence() {
    LLSortedChain<Integer> src = new LLSortedChain<>();
    for (int x : new int[] {4, 1, 4, 2, 1}) src.Insert(x);
    LLSortedChain<Integer> cp = new LLSortedChain<>(src);
    assertEquals(list(1, 1, 2, 4, 4), toList(cp));
    assertEquals(list(4, 4, 2, 1, 1), toListBackward(cp));
    cp.RemoveOccurrences(4);
    cp.Insert(9);
    assertEquals(list(1, 1, 2, 4, 4), toList(src));
    assertEquals(list(1, 1, 2, 9), toList(cp));
  }

  /* ====================================================================== */
  /* 4. Set & OrderedSet: null in WSet, backend diversi, IsEqual            */
  /* ====================================================================== */

  static Stream<Arguments> wsets() {
    return Stream.of(
      Arguments.of("WSet(VList)", (java.util.function.Supplier<WSet<Integer>>) WSet::new),
      Arguments.of("WSet(LLList)", (java.util.function.Supplier<WSet<Integer>>) () -> new WSet<>(new LLList<>(), new VList<>())));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("wsets")
  void wsetSupportsNullElementCorrectly(String name, java.util.function.Supplier<WSet<Integer>> f) {
    WSet<Integer> s = f.get();
    assertTrue(s.Insert(null));
    assertFalse(s.Insert(null));
    assertTrue(s.Insert(1));
    assertTrue(s.Insert(2));
    assertEquals(N(3), s.Size());
    assertTrue(s.Exists(null));
    assertEquals(N(1), s.Multiplicity(null));

    WSet<Integer> other = f.get();
    other.Insert(2);
    other.Insert(null);
    other.Insert(1);
    assertTrue(s.IsEqual((Set<?, Integer>) other));
    assertTrue(s.IsEqual((TraversableContainer<?, Integer>) other));

    WSet<Integer> inter = f.get();
    inter.Insert(null);
    inter.Insert(99);
    inter.Intersection(s);
    assertEquals(N(1), inter.Size());
    assertTrue(inter.Exists(null));

    assertTrue(s.Filter(Objects::nonNull));
    assertFalse(s.Exists(null));
    assertEquals(N(2), s.Size());

    assertTrue(s.Insert(null));
    assertTrue(s.Remove(null));
    assertFalse(s.Remove(null));
    s.Insert(null);
    s.RemoveOccurrences(null);
    assertFalse(s.Exists(null));
    assertEquals(N(2), s.Size());
  }

  @Test
  void worderedSetEqualityAndSingleElementRemovals() {
    WOrderedSet<Integer> a = new WOrderedSet<>();
    WOrderedSet<Integer> b = new WOrderedSet<Integer>(new LLSortedChain<Integer>(), new VList<Integer>());
    for (int x : new int[] {3, 1, 2, 2}) {
      a.Insert(x);
      b.Insert(x);
    }
    assertTrue(a.IsEqual(b));
    assertTrue(b.IsEqual(a));
    assertTrue(a.IsEqual((Set<?, Integer>) b));

    // Confronto con una List avente stessi valori ma duplicati: non deve risultare uguale
    VList<Integer> dup = new VList<>();
    dup.Insert(1); dup.Insert(2); dup.Insert(2);
    assertFalse(a.IsEqual((TraversableContainer<?, Integer>) dup));

    // Rimozione fino all'ultimo elemento tramite RemoveMin / RemoveMax / RemovePredecessor / RemoveSuccessor
    OrderedSet<?, Integer> s1 = new WOrderedSet<>();
    s1.Insert(10);
    s1.RemoveMin();
    assertTrue(s1.IsEmpty());

    s1.Insert(10);
    s1.RemoveMax();
    assertTrue(s1.IsEmpty());

    s1.Insert(10);
    s1.RemovePredecessor(20);
    assertTrue(s1.IsEmpty());

    s1.Insert(10);
    s1.RemoveSuccessor(0);
    assertTrue(s1.IsEmpty());
  }

  /* ====================================================================== */
  /* 5. Deqs (WStack, WQueue): null su SwapTop/TopNSwap e backend LLList    */
  /* ====================================================================== */

  @Test
  void stackAndQueueNullHandlingAndBackendEmpty() {
    for (WStack<Integer> stk : List.of(new WStack<Integer>(), new WStack<Integer>(new LLList<>()))) {
      // SwapTop / TopNSwap con null su pila vuota e non vuota
      stk.SwapTop(null);
      assertEquals(N(1), stk.Size());
      assertNull(stk.Top());
      assertNull(stk.TopNSwap(5));
      assertEquals(5, stk.Top());
      assertEquals(5, stk.TopNSwap(null));
      assertNull(stk.Top());
      assertNull(stk.TopNPop());
      assertTrue(stk.IsEmpty());

      // AllInserted / SomeInserted con null nel contenitore
      VList<Integer> withNull = new VList<>();
      withNull.Insert(1);
      withNull.Insert(null);
      withNull.Insert(2);
      assertTrue(stk.AllInserted(withNull));
      assertEquals(2, stk.TopNPop());
      assertNull(stk.TopNPop());
      assertEquals(1, stk.TopNPop());
      assertTrue(stk.IsEmpty());

      WStack<Integer> clonedEmpty = stk.Empty();
      assertNotSame(stk, clonedEmpty);
      assertTrue(clonedEmpty.IsEmpty());
      clonedEmpty.Push(42);
      assertTrue(stk.IsEmpty());
      assertEquals(42, clonedEmpty.TopNPop());
    }

    WQueue<Integer> llq = new WQueue<>(new LLList<>());
    VList<Integer> withNull = new VList<>();
    withNull.Insert(null);
    withNull.Insert(10);
    assertTrue(llq.SomeInserted(withNull));
    assertNull(llq.HeadNDequeue());
    assertEquals(10, llq.HeadNDequeue());
    assertTrue(llq.IsEmpty());

    WQueue<Integer> llqEmpty = llq.Empty();
    assertNotSame(llq, llqEmpty);
    llqEmpty.Enqueue(7);
    assertTrue(llq.IsEmpty());
    assertEquals(7, llqEmpty.HeadNDequeue());
  }

  /* ====================================================================== */
  /* 6. Utilities: Natural & MutableNatural                                 */
  /* ====================================================================== */

  @Test
  void naturalAndMutableNaturalContracts() {
    assertTrue(Natural.ZERO.IsZero());
    assertFalse(Natural.ZERO.IsNotZero());
    assertTrue(Natural.ONE.IsOne());
    assertFalse(Natural.ONE.IsNotOne());
    assertSame(Natural.ZERO, Natural.Of(0L));
    assertSame(Natural.ONE, Natural.Of(1L));
    assertSame(Natural.ZERO, Natural.Of(Natural.ZERO));
    assertSame(Natural.ONE, Natural.Of(Natural.ONE));
    assertEquals(Natural.Of(2L), Natural.ONE.Increment());
    assertEquals(Natural.ONE, Natural.Of(2L).Decrement());
    assertEquals("42", Natural.Of(42L).toString());
    assertNotEquals(Natural.ZERO, Natural.ONE);

    MutableNatural mn = new MutableNatural();
    assertTrue(mn.IsZero());
    assertEquals(0L, mn.GetLongNIncrement());
    assertTrue(mn.IsOne());
    assertEquals(Natural.ONE, mn.GetNIncrement());
    assertEquals(2L, mn.ToLong());
    assertEquals(Natural.Of(2L), mn.GetNDecrement());
    assertEquals(1L, mn.GetLongNDecrement());
    assertTrue(mn.IsZero());
    mn.One();
    assertTrue(mn.IsOne());
    mn.Zero();
    assertTrue(mn.IsZero());
    mn.Assign(5L);
    assertEquals(Natural.Of(5L), mn.ToNatural());
    mn.Assign(Natural.Of(7L));
    assertEquals(7L, mn.ToLong());
    mn.Assign(MutableNatural.Of(9L));
    assertEquals(9L, mn.ToLong());

    assertThrows(IllegalArgumentException.class, () -> new MutableNatural(-1L));
    assertThrows(IllegalArgumentException.class, () -> mn.Assign(-1L));
    assertThrows(NullPointerException.class, () -> new MutableNatural((Natural) null));
    assertThrows(NullPointerException.class, () -> new MutableNatural((MutableNatural) null));
    assertThrows(NullPointerException.class, () -> mn.Assign((Natural) null));
    assertThrows(NullPointerException.class, () -> mn.Assign((MutableNatural) null));
    mn.Zero();
    assertThrows(ArithmeticException.class, mn::Decrement);
    assertThrows(ArithmeticException.class, mn::GetNDecrement);
    assertThrows(ArithmeticException.class, mn::GetLongNDecrement);
    mn.Assign(Long.MAX_VALUE);
    assertThrows(ArithmeticException.class, mn::Increment);
    assertThrows(ArithmeticException.class, mn::GetNIncrement);
    assertThrows(ArithmeticException.class, mn::GetLongNIncrement);
  }

  /* ====================================================================== */
  /* 7. Contratti avanzati: stabilita, wrap-around, iteratori, backing      */
  /* ====================================================================== */

  static final class KeyTag implements Comparable<KeyTag> {
    final int key;
    final String tag;

    KeyTag(int key, String tag) {
      this.key = key;
      this.tag = tag;
    }

    @Override
    public int compareTo(KeyTag other) {
      return Integer.compare(this.key, other.key);
    }

    @Override
    public boolean equals(Object obj) {
      if (this == obj) return true;
      if (!(obj instanceof KeyTag other)) return false;
      return key == other.key && Objects.equals(tag, other.tag);
    }

    @Override
    public int hashCode() {
      return Objects.hash(key, tag);
    }
  }

  @Test
  void sortedChainsInsertIsStableForEqualKeys() {
    for (SortedChain<?, KeyTag> chain : List.<SortedChain<?, KeyTag>>of(
        new VSortedChain<KeyTag>(), new LLSortedChain<KeyTag>())) {
      KeyTag a = new KeyTag(2, "a");
      KeyTag b = new KeyTag(2, "b");
      KeyTag c = new KeyTag(2, "c");
      KeyTag low = new KeyTag(1, "low");
      KeyTag high = new KeyTag(3, "high");

      assertTrue(chain.Insert(high));
      assertTrue(chain.Insert(a));
      assertTrue(chain.Insert(low));
      assertTrue(chain.Insert(b));
      assertTrue(chain.Insert(c));

      assertEquals(list(low, a, b, c, high), toList(chain));
      assertFalse(chain.InsertIfAbsent(new KeyTag(2, "d")));
      assertEquals(N(1), chain.Search(new KeyTag(2, "probe")));
      assertTrue(chain.Remove(new KeyTag(2, "probe")));
      assertEquals(list(low, b, c, high), toList(chain));
    }
  }

  @Test
  void circularVectorsSwapGetNSetWithNullAndHeterogeneousConstructors() {
    CircularVector<Integer> cv = new CircularVector<>(N(4));
    for (int i = 0; i < 4; i++) cv.SetAt(i + 1, N(i));
    cv.ShiftLeft(N(0), N(3)); // start = 3
    cv.SetAt(2, N(1));
    cv.SetAt(3, N(2));
    cv.SetAt(4, N(3));
    assertEquals(list(4, 2, 3, 4), toList(cv));

    assertEquals(2, cv.GetNSetAt(null, N(1)));
    assertEquals(4, cv.GetNSetFirst(null));
    assertEquals(4, cv.GetNSetLast(10));
    assertEquals(list(null, null, 3, 10), toList(cv));
    cv.Swap(N(0), N(2));
    assertEquals(list(3, null, null, 10), toList(cv));
    assertThrows(IndexOutOfBoundsException.class, () -> cv.Swap(N(0), N(4)));
    assertThrows(IndexOutOfBoundsException.class, () -> cv.Swap(null, N(0)));
    assertEquals(list(3, null, null, 10), toList(cv));

    DynCircularVector<Integer> dcv = new DynCircularVector<>();
    for (int i = 1; i <= 5; i++) dcv.InsertLast(i);
    assertEquals(1, dcv.FirstNRemove());
    assertEquals(2, dcv.FirstNRemove());
    dcv.InsertLast(6);
    assertEquals(list(3, 4, 5, 6), toList(dcv));
    dcv.Swap(N(0), N(3));
    assertEquals(6, dcv.GetNSetFirst(null));
    assertNull(dcv.GetNSetFirst(9));
    assertEquals(list(9, 4, 5, 3), toList(dcv));

    // Costruttori da TraversableContainer eterogenei (LLList, WOrderedSet, vuoto)
    LLList<Integer> src = new LLList<>();
    src.Insert(7); src.Insert(8); src.Insert(9);
    WOrderedSet<Integer> oset = new WOrderedSet<>(src);
    assertEquals(list(7, 8, 9), toList(new CircularVector<>(src)));
    assertEquals(list(7, 8, 9), toList(new DynCircularVector<>(oset)));
    assertTrue(new CircularVector<>(new LLList<Integer>()).IsEmpty());
    assertTrue(new DynCircularVector<>(new LLList<Integer>()).IsEmpty());
  }

  @Test
  void iteratorPositionAfterEarlyForEachStopAndReset() {
    LLList<Integer> src = new LLList<>();
    for (int i = 1; i <= 5; i++) src.InsertLast(i);

    for (var seq : List.<apsd.interfaces.containers.sequences.Sequence<?, Integer>>of(
        new Vector<>(src), new CircularVector<>(src), new DynCircularVector<>(src),
        new VList<>(src), new LLList<>(src), new VSortedChain<>(src), new LLSortedChain<>(src))) {
      var fit = seq.FIterator();
      assertTrue(fit.ForEachForward(x -> x == 3));
      assertTrue(fit.IsValid());
      assertEquals(4, fit.GetCurrent());
      assertEquals(4, fit.DataNNext());
      assertEquals(5, fit.DataNNext());
      assertFalse(fit.IsValid());
      fit.Reset();
      assertEquals(1, fit.GetCurrent());

      var bit = seq.BIterator();
      assertTrue(bit.ForEachBackward(x -> x == 3));
      assertTrue(bit.IsValid());
      assertEquals(2, bit.GetCurrent());
      assertEquals(2, bit.DataNPrev());
      assertEquals(1, bit.DataNPrev());
      assertFalse(bit.IsValid());
      bit.Reset();
      assertEquals(5, bit.GetCurrent());
    }
  }

  @Test
  void setIsEqualAsTraversableContainerChecksMultiplicities() {
    WSet<Integer> s1 = new WSet<>();
    s1.Insert(1); s1.Insert(2);
    WSet<Integer> s2 = new WSet<>(new LLList<>(), new VList<>());
    s2.Insert(2); s2.Insert(1);
    WOrderedSet<Integer> os = new WOrderedSet<>();
    os.Insert(2); os.Insert(1);

    VList<Integer> sameMultiset = new VList<>();
    sameMultiset.Insert(2); sameMultiset.Insert(1);
    VList<Integer> dup = new VList<>();
    dup.Insert(1); dup.Insert(1); dup.Insert(2);
    VList<Integer> sameSizeDiffElem = new VList<>();
    sameSizeDiffElem.Insert(1); sameSizeDiffElem.Insert(1);

    assertTrue(s1.IsEqual((TraversableContainer<?, Integer>) sameMultiset));
    assertTrue(s2.IsEqual((TraversableContainer<?, Integer>) sameMultiset));
    assertTrue(os.IsEqual((TraversableContainer<?, Integer>) sameMultiset));
    assertFalse(s1.IsEqual((TraversableContainer<?, Integer>) dup));
    assertFalse(s1.IsEqual((TraversableContainer<?, Integer>) sameSizeDiffElem));
    assertFalse(os.IsEqual((TraversableContainer<?, Integer>) sameSizeDiffElem));
  }

  @Test
  void deqsWrapExistingLLListBidirectionally() {
    LLList<Integer> stackBacking = new LLList<>();
    stackBacking.InsertLast(10);
    stackBacking.InsertLast(20);
    WStack<Integer> stk = new WStack<>(stackBacking);
    stk.Push(5);
    assertEquals(list(5, 10, 20), toList(stackBacking));
    assertEquals(5, stk.TopNPop());
    assertEquals(list(10, 20), toList(stackBacking));

    LLList<Integer> queueBacking = new LLList<>();
    queueBacking.InsertLast(10);
    queueBacking.InsertLast(20);
    WQueue<Integer> que = new WQueue<>(queueBacking);
    que.Enqueue(30);
    assertEquals(list(10, 20, 30), toList(queueBacking));
    assertEquals(10, que.HeadNDequeue());
    assertEquals(list(20, 30), toList(queueBacking));
  }
}
