package com.perch.clock

/** One TalkBack label for the big clock, e.g. "10:30 PM", instead of a stop per digit. [ampm] is null in 24 h. */
fun spokenTime(time: String, ampm: String?): String = if (ampm == null) time else "$time ${ampm.uppercase()}"
