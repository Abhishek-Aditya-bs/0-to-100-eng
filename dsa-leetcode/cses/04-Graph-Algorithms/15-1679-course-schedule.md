# 15. Course Schedule

> **CSES 1679** · [Task page](https://cses.fi/problemset/task/1679)
> **Difficulty** ★★☆☆☆ · **Pattern** Topological sort (Kahn peeling)
> **LeetCode cousin** Course Schedule II (LC 210) — the same problem
> with the same name, 0-indexed
> **Harness** FastIO required

---

## 1. The problem

You must complete `n` courses. There are `m` requirements of the form
"course `a` has to be completed before course `b`". Print an order in
which all `n` courses can be taken, or report that none exists.

**Input.** First line `n` and `m`. Then `m` lines `a b` — course `a`
must come before course `b`.

**Output.** Any valid order of all `n` courses, on one line. If no
order exists, print `IMPOSSIBLE`.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
5 3
1 2
3 1
4 5

Output
3 4 1 5 2
```

`3` before `1` before `2`, and `4` before `5`. Courses `3` and `4` have
no prerequisites so either may open the list; the code below happens to
reproduce the sample line exactly.

---

## 2. What is really being asked

**This is a topological sort with a costume on.** Requirements are
directed edges `a → b`, courses are nodes, and "an order in which all
courses can be taken" is the definition of a topological order.

**The `IMPOSSIBLE` case is cycle detection, for free.** A directed
graph has a topological order if and only if it is acyclic. You never
need to *find* the cycle here — CSES 1678 is that question — only to
notice that one exists.

**Any order is accepted, which removes all the pressure.** There is no
tie-break rule, no lexicographic requirement. Whichever ready course
you take next, the remaining problem is the same shape, so a plain
FIFO queue is enough — no heap, no sorting.

---

## 3. Brute force

**The honest first idea: try orderings.** Generate a permutation of
the `n` courses, check every requirement against it, stop at the first
one that survives.

**Cost.** Time `O(n! · m)`, space `O(n)`.

```
n! at n = 12  ⇒  4.8 × 10⁸   (already over the 1 s budget)
n! at n = 20  ⇒  2.4 × 10¹⁸
n! at n = 10⁵ ⇒  a number with ~4.6 × 10⁵ digits
```

**Read it as:** permutation search is finished as a strategy before
`n` reaches the size of a classroom, let alone `10⁵`.

- `n!` — the number of orderings of `n` courses
- `m` — the cost of validating one ordering

**The next honest idea is closer but still wrong: repeatedly scan for
a course with no unmet prerequisite.** That is the right *shape*, but
a fresh scan per emitted course costs `O(n²) = 10¹⁰`, about 100 s.

**The repair is to stop rescanning.** Only the courses just unlocked
can have become ready, so maintain a queue of ready courses instead of
searching for them. That single change is Kahn's algorithm and turns
`O(n²)` into `O(n + m)`.

---

## 4. Optimal approach

Count, for each course, how many prerequisites it still has. Courses
at zero are ready. Take a ready course, cross it off its successors'
counters, and enqueue anything that drops to zero.

```
  indeg:  1→1   2→1   3→0   4→0   5→1

  queue [3 4]
    pop 3  ──► indeg[1] 1→0  ──► queue [4 1]
    pop 4  ──► indeg[5] 1→0  ──► queue [1 5]
    pop 1  ──► indeg[2] 1→0  ──► queue [5 2]
    pop 5                        queue [2]
    pop 2                        queue []

  emitted 5 of 5 courses   ⇒   3 4 1 5 2
```

**Read it as:** the queue is exactly the set of courses whose
prerequisites are all already on the printed list.

- `indeg[v]` — prerequisites of `v` not yet taken
- "pop" — emit that course and relax its outgoing requirements

**Steps.**

1. Build a CSR adjacency and an `indeg[]` array in one read pass.
2. Seed the queue with every course of in-degree `0`.
3. Pop `u`, append it to the answer, and for each requirement
   `u → v` decrement `indeg[v]`, enqueueing `v` when it hits `0`.
4. If fewer than `n` courses were emitted, print `IMPOSSIBLE`.

**Invariant.** Every course already emitted has all of its
prerequisites emitted earlier — which is precisely what the output
must satisfy.

**Why "fewer than `n`" means a cycle.** If courses remain, each has
in-degree `≥ 1`, so each has an unemitted prerequisite. Walk
backwards from any of them; after `n + 1` steps you must revisit a
course, and that repeat is a cycle. So `qt < n` and "cyclic" are the
same statement.

**Why Kahn and not DFS post-order here.** Both are `O(n + m)` and both
are correct. But the DFS version is naturally recursive, and at
`n = 10⁵` a chain-shaped prerequisite graph is `10⁵` nested frames
against the JVM's `~512 kB` default stack — `StackOverflowError`,
reported by CSES as a runtime error. Kahn's queue is a flat `int[]`
loop with no stack at all, so it needs neither an explicit stack nor
the toolkit's `1 << 26` thread. When two linear algorithms tie, pick
the one that cannot overflow.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        int[] ea = new int[m], eb = new int[m];
        int[] st = new int[n + 1];
        int[] indeg = new int[n];
        for (int i = 0; i < m; i++) {
            int a = io.nextInt() - 1, b = io.nextInt() - 1;
            ea[i] = a;
            eb[i] = b;
            st[a + 1]++;
            indeg[b]++;             // duplicates count twice: fine
        }
        for (int v = 0; v < n; v++) st[v + 1] += st[v];
        int[] pos = Arrays.copyOf(st, n + 1);
        int[] to = new int[m];
        for (int i = 0; i < m; i++) to[pos[ea[i]]++] = eb[i];

        int[] q = new int[n];       // the queue IS the answer
        int qh = 0, qt = 0;
        for (int v = 0; v < n; v++) if (indeg[v] == 0) q[qt++] = v;
        while (qh < qt) {
            int u = q[qh++];
            for (int e = st[u]; e < st[u + 1]; e++) {
                int v = to[e];
                if (--indeg[v] == 0) q[qt++] = v;
            }
        }

        if (qt < n) {               // something never became ready
            io.println("IMPOSSIBLE");
            io.flush();
            return;
        }
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < n; i++) {
            line.append(q[i] + 1);
            if (i + 1 < n) line.append(' ');
        }
        io.println(line);
        io.flush();
    }

    // ---------- harness, 00-Java-Toolkit.md §3 ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder();

        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void println(Object o) { sb.append(o).append('\n'); }
        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Try permutations | `O(n!·m)` | `O(n)` | dead past n ≈ 12 |
| Rescan for ready | `O(n² + m)` | `O(n+m)` | ~100 s — TLE |
| Kahn's algorithm | `O(n + m)` | `O(n+m)` | `3·10⁵` — AC |

Memory: `to[2·10⁵]` plus four `int[10⁵]` arrays — about 2.4 MB.

---

## 7. Gotchas

- **The queue array is the answer.** Sizing it `n` and never draining
  it means `q[0 … qt−1]` is already the topological order — no second
  list, no `ArrayList<Integer>` boxing. Toolkit trap 6.
- **`qt < n`, not `qh < n`.** The loop ends with `qh == qt`; the count
  of *emitted* courses is `qt`. Comparing the wrong cursor prints an
  order that silently omits courses.
- **No recursion, by choice.** DFS topological sort is equally correct
  and equally linear, but at `n = 10⁵` it needs the toolkit's
  `1 << 26` stack thread. Kahn needs nothing.
- **Duplicate requirements are harmless.** `1 2` twice raises
  `indeg[2]` to `2` and decrements it twice. Do not de-duplicate —
  that would cost a set lookup per edge for no gain.
- **A self-requirement `a a` is `IMPOSSIBLE`,** and falls out of the
  code: `indeg[a]` can never reach `0`. Worth checking, not worth
  special-casing.
- **One output line, space separated,** built in a single
  `StringBuilder`. `10⁵` calls to `System.out.println` is trap 2.

---

## 8. Interview angle

- **The probe is "prove your answer is valid, or prove none exists."**
  Say the in-degree invariant and the "every remaining node has a
  predecessor, so walk back and repeat" pigeonhole argument. Those two
  sentences are the whole proof.
- **Expect "BFS or DFS?"** Both work. The good answer names the
  trade-off: Kahn detects the cycle by counting and never recurses;
  DFS post-order gives you the cycle itself for free. Pick by what the
  problem asks for — CSES 1678 wants the cycle, this one does not.
- **Follow-up: lexicographically smallest order.** Swap the FIFO queue
  for a min-heap, paying `O((n + m) log n)`. Cheap change, and a
  common interview twist.
- **Transfers to** LC 207 / 210, build-system ordering (Maven module
  graphs, Gradle task graphs), and Spring's bean dependency
  resolution — which reports a cycle with exactly this failure mode.
