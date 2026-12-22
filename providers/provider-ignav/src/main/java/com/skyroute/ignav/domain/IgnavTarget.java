package com.skyroute.ignav.domain;

import java.net.URI;

/**
 * Where the client sends its calls. The three values travel together, so a call cannot go to one place and be
 * reported as another (BR1.2). In the main code only {@link CallMode} creates it (ArchUnit); tests create it with the
 * address of a stub and an invented key.
 *
 * @param address the address of Ignav or of its stand-in
 * @param apiKey {@code null} for the stand-in
 * @param realCall what every answer says about the call
 */
public record IgnavTarget(URI address, ApiKey apiKey, boolean realCall) {}
