# 17. Tree Isomorphism I

> **CSES 1700** · [Task page](https://cses.fi/problemset/task/1700)
> **Difficulty** ★★★★☆ · **Pattern** AHU canonical form, interned ids
> **LeetCode cousin** Flip Equivalent Binary Trees (951)
> **Harness** FastIO required

---

## 1. The problem

You get `t` test cases. Each gives `n`, then two **rooted** trees on
`n` nodes, both rooted at node `1`, each described by `n − 1` edges.
Print `YES` if the two trees are isomorphic — if one can be redrawn as
the other — and `NO` otherwise.

**Input** — `t`, then per test: `n`, then `n − 1` edge lines for tree
one, then `n − 1` edge lines for tree two. **Output** — one `YES` or
`NO` per test.

| Quantity | Range |
|---|---|
| `t` | `1 ≤ t ≤ 1000` |
| `n` | `2 ≤ n ≤ 10⁵` |
| Σ `n` over all tests | `≤ 10⁵` |
| Time / memory | 1.00 s / 512 MB |

**Example**

```
Input
2
3
1 2
2 3
1 2
1 3
3
1 2
2 3
1 3
3 2

Output
NO
YES
```

In test 1 the first tree is a chain hanging below the root and the
second is a root with two leaf children — different shapes, so `NO`.
In test 2 both are chains of three nodes rooted at `1`; only the labels
differ, so `YES`.

---

## 2. What is really being asked

**Isomorphism is a question about shape, and node numbers are noise.**
Two rooted trees are isomorphic exactly when you can reorder each
node's children until the two drawings are literally identical. So the
task is: compute something that depends on shape and nothing else, then
compare it.

**Shape is defined bottom-up.** A node's shape is completely determined
by the **multiset** of its children's shapes — multiset, not list,
because the order children happen to appear in the input is meaningless.
Sort the children's shape descriptors and you have killed the order.

**The whole problem is now one design decision: what is a "shape
descriptor"?** Get it wrong and you write `O(n²)` characters. Get it
right and the algorithm is thirty lines. That decision is section 4.

---

## 3. Brute force

**The honest first idea.** Recurse: `same(u, v)` is true when `u` and
`v` have the same number of children and there is *some* pairing of
`u`'s children with `v`'s children under which each pair matches.

**Cost.** Checking "some pairing" by trying them all is `O(k!)` for a
node of `k` children.

```
a root with k = 10 children  ⇒  10! = 3.6·10⁶ pairings
a root with k = 20 children  ⇒  20! ≈ 2.4·10¹⁸   ⇒  hopeless
and a star at n = 10⁵ gives k = 10⁵ − 1
```

**Read it as:** a star graph kills the permutation approach instantly,
so children must be *matched by sorting*, not by search.

You could rescue it with bipartite matching per node, which is
polynomial but heavy. Canonical forms make the matching trivial
instead: if every child carries a comparable name, sorting **is** the
matching.

---

## 4. Optimal approach

This is the **AHU algorithm** (Aho–Hopcroft–Ullman). Give every node an
integer id such that

> two nodes share an id ⟺ the subtrees below them are isomorphic.

Build it bottom-up. A leaf has no children, so its key is the empty
list. An internal node's key is the **sorted** list of its children's
ids. Keep one dictionary from key to id, shared by both trees, and
intern each key the first time it is seen.

```
   dictionary built while processing test 1

     key  ""        → id 0     a leaf
     key  "0,"      → id 1     one leaf child
     key  "1,"      → id 2     one child of shape 1
     key  "0,0,"    → id 3     two leaf children

   tree A: path 1—2—3                tree B: star at 1

        1   id 2                        1   id 3
        │                               ├── 2   id 0
        2   id 1                        └── 3   id 0
        │
        3   id 0

   root ids 2 ≠ 3  ⇒  NO
```

**Read it as:** ids are handed out in order of first sighting, so the
same integer means the same shape — across both trees, because they
share the dictionary.

- `"0,0,"` — the key for a node with two children, both of shape `0`
- the trailing comma is a separator, so `"1,1,"` cannot be confused
  with `"11,"`

### Why not the textbook parenthesis string

Classic AHU writes a leaf as `()` and an internal node as `(` +
children's strings concatenated + `)`. It is correct and it is a trap:

```
a path of n nodes  ⇒  the root's string is 2n characters
total over all nodes ≈ n²/2 = 5·10⁹ characters at n = 10⁵
```

**Read it as:** nesting the strings makes each one as long as its whole
subtree, so the total is quadratic. Interning to an `int` makes a
node's key as long as its **child count**, so `Σ |key| = n − 1`, and
the whole pass is linear in the tree.

### The steps

1. Read tree one. Iterative BFS from node `1` gives a visit order and
   a parent array. No recursion — a `10⁵`-node path would overflow the
   JVM's 512 kB stack (toolkit trap 5).
2. Walk that order **backwards**, so every child is finished before its
   parent. For node `u`, gather the ids of its neighbours except its
   parent, sort them, join with commas, intern the key.
3. Repeat for tree two **with the same dictionary**.
4. `YES` iff the two roots ended up with the same id.

**Invariant.** After a node is processed, its id equals the id of every
node anywhere whose subtree is isomorphic to its own — provable by
induction on height, because the key is a canonical encoding of the
multiset of child ids and the children already satisfy the invariant.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int t = io.nextInt();
        StringBuilder out = new StringBuilder();
        while (t-- > 0) {
            int n = io.nextInt();
            // one shared dictionary per test: same shape -> same id
            HashMap<String, Integer> map = new HashMap<>();
            int a = canon(io, n, map);
            int b = canon(io, n, map);
            out.append(a == b ? "YES" : "NO").append('\n');
        }
        System.out.print(out);
        System.out.flush();
    }

    // reads one tree rooted at 1, returns its canonical id
    static int canon(FastIO io, int n, HashMap<String, Integer> map)
            throws IOException {
        int[] head = new int[n + 1];
        Arrays.fill(head, -1);
        int[] nxt = new int[2 * (n - 1)];
        int[] to = new int[2 * (n - 1)];
        int ec = 0;
        for (int i = 0; i < n - 1; i++) {
            int x = io.nextInt(), y = io.nextInt();
            to[ec] = y; nxt[ec] = head[x]; head[x] = ec++;
            to[ec] = x; nxt[ec] = head[y]; head[y] = ec++;
        }

        int[] order = new int[n], par = new int[n + 1];
        boolean[] seen = new boolean[n + 1];
        int qt = 0;
        order[qt++] = 1; seen[1] = true;
        for (int qh = 0; qh < qt; qh++) {        // iterative BFS
            int u = order[qh];
            for (int e = head[u]; e != -1; e = nxt[e]) {
                int v = to[e];
                if (seen[v]) continue;
                seen[v] = true;
                par[v] = u;
                order[qt++] = v;
            }
        }

        int[] id = new int[n + 1];
        int[] buf = new int[n];
        StringBuilder sb = new StringBuilder();
        for (int i = n - 1; i >= 0; i--) {   // children first
            int u = order[i], k = 0;
            for (int e = head[u]; e != -1; e = nxt[e]) {
                int v = to[e];
                if (v == par[u]) continue;   // par[1] == 0
                buf[k++] = id[v];
            }
            Arrays.sort(buf, 0, k);              // shape, not labels
            sb.setLength(0);
            for (int j = 0; j < k; j++) sb.append(buf[j]).append(',');
            String key = sb.toString();
            Integer got = map.get(key);
            if (got == null) { got = map.size(); map.put(key, got); }
            id[u] = got;
        }
        return id[1];
    }

    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;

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
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Try child pairings | `O(k!)` per node | `O(n)` | hopeless on a star |
| Nested AHU strings | `O(n²)` chars | `O(n²)` | 5·10⁹ chars — MLE |
| AHU with interning | `O(n log n)` | `O(n)` | 0.17 s — AC |

The `log n` is the per-node sort of child ids; summed over all nodes it
is `O(n log n)` because `Σ` child counts is `n − 1`.

---

## 7. Gotchas

- **The dictionary must be shared by the two trees of a test.** Build a
  fresh map per test if you like, but both `canon` calls inside one
  test must use the *same* map, or the ids mean nothing to each other
  and every answer is `NO`.
- **Never build nested strings.** It passes every small test and then
  dies on the `10⁵`-node path with a memory or time limit. This is the
  one decision the problem is actually testing.
- **Sort the child ids.** Forgetting the sort makes the answer depend
  on input edge order — it still prints `YES` for identical input and
  `NO` for a shuffled copy of the same tree.
- **`Σ n ≤ 10⁵`, not `n ≤ 10⁵` per test.** You may allocate fresh
  arrays per test; total allocation stays linear. What you may not do
  is allocate `10⁵`-sized arrays for each of `1000` tests.
- **One `StringBuilder` for all `t` answers.** `println` per test is
  toolkit trap 2, and `t` reaches `1000`.

---

## 8. Interview angle

- This is the **"serialize a subtree and intern it"** pattern, and the
  interviewer will recognise the name AHU. Saying "canonical form, not
  pairwise comparison" early is what separates a clean answer from
  twenty minutes of recursive matching.
- **The follow-up is always hashing:** replace the dictionary with a
  64-bit hash of the sorted child hashes. Faster and shorter, but now
  answers can be wrong on a collision. The right response is to name
  the trade-off and say you would randomise the mixing constants —
  fixed constants are what anti-hash tests target.
- **The second follow-up is dropping the root**, which is the very next
  problem in this folder (CSES 1701) and needs a canonically chosen
  root — the centroid.
- Transfers directly to LeetCode 652 (Find Duplicate Subtrees), which
  is this interning trick verbatim, and 951 (Flip Equivalent Binary
  Trees), which is rooted isomorphism restricted to two children.
