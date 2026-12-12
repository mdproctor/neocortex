/*
 * Copyright 2026-Present The Case Hub Authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.casehub.neocortex.cognition.core;

import io.casehub.neocortex.cognition.core.CognitionConfig.Subsystem;

import java.util.Locale;

/**
 * One line of the capability manifest: whether a cognitive capability is switched on and
 * whether the pipeline actually has something wired behind it.
 *
 * @param name    kebab-case capability name
 * @param flagged true when the capability has a {@link Subsystem} flag in {@link CognitionConfig}
 * @param enabled the flag value; always true for capabilities that have no flag
 * @param wired   true when the collaborator the capability needs is present in this pipeline
 * @param note    what "wired" was judged on, or why it can never be wired
 */
public record CapabilityStatus(String name, boolean flagged, boolean enabled, boolean wired, String note) {

    /** True when the capability can do something in this pipeline. */
    public boolean live() {
        return enabled && wired;
    }

    public static String nameOf(Subsystem subsystem) {
        return subsystem.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    static CapabilityStatus flagged(Subsystem subsystem, boolean enabled, boolean wired, String note) {
        return new CapabilityStatus(nameOf(subsystem), true, enabled, wired, note);
    }

    static CapabilityStatus unflagged(String name, boolean wired, String note) {
        return new CapabilityStatus(name, false, true, wired, note);
    }

    /**
     * A capability the host switches on by a call or property rather than by a subsystem flag:
     * reported as enabled only once opted in, so an un-opted capability reads "off", not unwired.
     */
    static CapabilityStatus optIn(String name, boolean optedIn, String note) {
        return new CapabilityStatus(name, false, optedIn, optedIn, note);
    }

    @Override
    public String toString() {
        String state = !enabled ? "off" : wired ? "live" : "ENABLED BUT NOT WIRED";
        return name + ": " + state + " (" + note + ")";
    }
}
