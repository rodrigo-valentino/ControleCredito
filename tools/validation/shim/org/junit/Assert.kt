package org.junit
object Assert {
    @JvmStatic fun assertEquals(a: Any?, b: Any?) { if (a != b) throw AssertionError("expected <$a> but was <$b>") }
    @JvmStatic fun assertEquals(a: Long, b: Long) { if (a != b) throw AssertionError("expected <$a> but was <$b>") }
    @JvmStatic fun assertTrue(c: Boolean) { if (!c) throw AssertionError("expected true") }
    @JvmStatic fun assertTrue(m: String, c: Boolean) { if (!c) throw AssertionError(m) }
    @JvmStatic fun assertFalse(c: Boolean) { if (c) throw AssertionError("expected false") }
    @JvmStatic fun assertNull(a: Any?) { if (a != null) throw AssertionError("expected null but was <$a>") }
    @JvmStatic fun assertNotNull(a: Any?) { if (a == null) throw AssertionError("expected not null") }
    @JvmStatic fun fail() { throw AssertionError("fail()") }
    @JvmStatic fun fail(m: String) { throw AssertionError(m) }
}
