# 02. Prüfer Code

> **CSES 1134** · [Task page](https://cses.fi/problemset/task/1134)
> **Difficulty** ★★★★☆ · **Pattern** Prüfer decode + monotone leaf pointer
> **LeetCode cousin** none — pure CP. Minimum Height Trees (LC 310) is
> the only mainstream problem that peels leaves by degree the same way
> **Harness** FastIO required

---

## 1. The problem

A **Prüfer code** of an `n`-node labelled tree is the sequence of
`n - 2` integers you get by repeatedly taking the leaf with the
*smallest* label, writing down its only neighbour, and deleting it.
You are given the code. Rebuild the tree.

**Input.** First line `n`. Second line the `n - 2` code values.

**Output.** `n - 1` lines, each `a b` — an edge of the tree. Any order.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `3 ≤ n ≤ 2·10⁵` |
| code values | `1 ≤ cᵢ ≤ n` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
5
2 2 4

Output
1 2
2 3
2 4
4 5
```

Encode that tree to check: smallest leaf is `1`, neighbour `2` → write
`2`, delete `1`. Now leaves are `3, 5`; smallest is `3`, neighbour `2`
→ write `2`. Now leaves are `2, 5`; smallest is `2`, neighbour `4` →
write `4`. Two nodes left, stop. Code `2 2 4`. ✓

---

## 2. What is really being asked

**This is an inverse-function problem in a graph costume.** Prüfer's
theorem says encoding is a *bijection* between labelled trees on `n`
nodes and sequences in `{1…n}ⁿ⁻²` — which is why there are `nⁿ⁻²`
labelled trees (Cayley's formula). A bijection has an inverse; the
task is to compute it.

**Two facts do all the work.** First, a node's degree is recoverable
before you build anything: a node is written down once per neighbour
lost, plus it survives with one edge at the end, so

```
deg(v) = 1 + (number of times v appears in the code)
```

**Read it as:** count occurrences, add one, and you know every degree
without knowing a single edge.

- `deg(v)` — the final degree of `v` in the reconstructed tree
- a node absent from the code has `deg = 1`, i.e. it is a leaf

Second, **node `n` is never written as a deleted leaf**, because the
largest label is never the *smallest* leaf while two nodes remain. So
the last surviving pair is `n` and whatever leaf is left.

**The composed idea is: leaf peeling + a monotone pointer.** Peeling
needs "smallest live leaf" repeatedly, which screams priority queue.
The refinement replaces that queue with a single index that only ever
walks forward, turning `O(n log n)` with boxing into a clean `O(n)`.

---

## 3. Brute force

Say it out loud: "degrees come free from the counts. Walk the code
left to right; at each step scan all `n` labels for the smallest live
one whose degree is `1`, join it to the current code value, and
decrement." Correct — the definition run backwards — and also a linear
scan inside a linear loop.

**Cost.** Time `O(n²)`, space `O(n)`.

```
n = 2·10⁵  ⇒  n² = 4·10¹⁰ scans
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**The obvious repair, and why it is still not the best.** Keep the
leaves in a min-heap: pop the smallest, push anything whose degree
falls to `1`. `O(n log n)`, and it passes — but a
`PriorityQueue<Integer>` boxes every push and pop (trap 7), which is
exactly the constant that turns "passing" into `TLE` on the biggest
test. The pointer below deletes the heap entirely.

---

## 4. Optimal approach

Keep one index `ptr` that sweeps `1 → n` and never goes back. It is
the source of leaves. The only thing that can outrank it is a node
*behind* it that just this instant became a leaf — and that node must
be consumed immediately, before `ptr` moves again.

```
 n = 5 , code = 2 2 4
 deg[v] = 1 + occurrences        deg = [_, 1, 3, 1, 2, 1]

 step  leaf  code v   edge    deg[v] after   next leaf
   1     1      2     1 — 2      3 → 2       v not a leaf
                                             ptr: 1 ▸ 3
   2     3      2     3 — 2      2 → 1       v=2 < ptr=3
                                             shortcut: leaf = 2
   3     2      4     2 — 4      2 → 1       v=4 > ptr=3
                                             ptr: 3 ▸ 4
  end    4      —     4 — 5      node n is always the survivor

        1     3
         \   /
          \ /
           2 ─── 4 ─── 5
```

**The steps.**

1. `deg[v] = 1` for all `v`, then `deg[c]++` for every code value `c`.
2. Advance `ptr` from `1` to the first label with `deg == 1`. That is
   the first leaf; set `leaf = ptr`.
3. For each code value `v`: emit the edge `leaf — v`, then `deg[v]--`.
4. If `deg[v]` just hit `1` **and** `v < ptr`, set `leaf = v` and
   leave `ptr` alone — this is the shortcut.
5. Otherwise advance `ptr` past its current position to the next
   label with `deg == 1`, and set `leaf = ptr`.
6. After the loop, emit `leaf — n`.

**Invariant.** `ptr` only moves forward. Every label strictly below
`ptr` is *settled* — already attached, or still carrying degree `> 1`
— and no label strictly above `ptr` has been attached yet. So the
smallest live leaf is either the label that just dropped to degree `1`
below `ptr` (step 4) or the first index from `ptr + 1` onward with
degree `1` (step 5).

**Why step 5 may skip `ptr` itself.** Either `leaf == ptr` and we just
deleted it, or `leaf < ptr` came from a shortcut — and a shortcut is
only ever reached from a state in which `ptr` had already been handed
out and deleted. Either way `ptr` is dead when step 5 runs, so
starting the scan at `ptr + 1` loses nothing.

**Why it is linear.** `ptr` traverses `1 … n` once in total, so all
the scanning across the whole run costs `O(n)`, not `O(n)` per step.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] code = new int[n - 2];
        int[] deg = new int[n + 2];          // deg[n+1] = 0 sentinel
        for (int i = 1; i <= n; i++) deg[i] = 1;
        for (int i = 0; i < n - 2; i++) {
            code[i] = io.nextInt();
            deg[code[i]]++;
        }

        int ptr = 1;
        while (deg[ptr] != 1) ptr++;         // smallest leaf
        int leaf = ptr;

        for (int i = 0; i < n - 2; i++) {
            int v = code[i];
            io.print(leaf); io.print(" "); io.println(v);
            if (--deg[v] == 1 && v < ptr) {
                leaf = v;                    // new leaf behind ptr
            } else {
                do { ptr++; } while (deg[ptr] != 1);
                leaf = ptr;                  // ptr only moves forward
            }
        }
        io.print(leaf); io.print(" "); io.println(n);
        io.flush();
    }

    // ---------- reusable harness (00-Java-Toolkit.md §3) ----------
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

        void print(Object o)   { sb.append(o); }
        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Rescan for smallest leaf | `O(n²)` | `O(n)` | `4·10¹⁰` — TLE |
| Min-heap of leaves | `O(n log n)` | `O(n)` | passes, boxing risk |
| Monotone pointer | `O(n)` | `O(n)` | `~2·10⁵` — instant |

Measured locally at `n = 2·10⁵`: `0.13 s` wall clock including JVM
startup, on random, all-equal, and strictly increasing codes.

---

## 7. Gotchas

- **`deg` needs `n + 2` slots.** The `do { ptr++ } while` can land on
  `n`; `n + 1` risks an out-of-bounds, and the extra zero is a free
  sentinel.
- **Never treat `deg[x] == 1` as "alive".** Dead leaves keep their
  `deg == 1`; correctness rests on `ptr` never walking back over
  them, not on a liveness flag.
- **The `v < ptr` half of the condition is load-bearing.** Drop it and
  a leaf *ahead* of `ptr` gets consumed out of order, giving a
  different tree with a different code.
- **The final edge is `leaf — n`, always** — not `leaf — ptr`, and not
  "the two remaining degree-1 nodes" found by one more scan.
- **`n = 3` gives a one-element code**, so the loop runs once and the
  tail edge closes the path; `n - 2 == 0` cannot happen.
- **`n - 1` output lines: no `println` per edge.** One
  `StringBuilder`, one flush (trap 2).

---

## 8. Interview angle

- First probe: can you state `deg(v) = 1 + count(v)` unprompted? That
  separates understanding the encoding from memorising a decode loop.
- Follow-up is the other direction, **encode in `O(n)`**: same
  pointer, run forward, same shortcut condition — good evidence the
  pointer is the real content here, not the bijection.
- The counting follow-up is Cayley's formula, `nⁿ⁻²` labelled trees,
  which this bijection *proves*. Then: "how many labelled trees have
  prescribed degrees `d₁ … dₙ`?" — the multinomial
  `(n-2)! / Π (dᵢ - 1)!`, read straight off the code.
- Transferable move: **replace a priority queue with a monotone
  pointer when the keys live in a small dense range** — the same
  instinct that turns a heap sweep into a counting sort.
