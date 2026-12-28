# Release notes

The section of a version is published on its [release page](https://github.com/haumacher/mjSIP/releases). There, 
you also find the notes of the versions before 2.0.1.

## 2.1.0

### New features
- **Encrypted calls** (#7): Audio is encrypted with SRTP, if the remote party offers it. With the new option `--srtp yes`, 
  encryption is offered in outgoing calls, and calls without encryption are refused. The keys are only secret, if SIP is 
  transmitted with TLS (see README, "Encrypted media").

### Bug fixes
- **Incoming calls without an offer**: Calls in which the caller leaves the choice of the media to the called party failed 
  with a `NullPointerException`.

### Upgrade hints
- A custom `StreamerFactory` refuses encrypted-only calls, until it uses the sockets of `FlowSpec.getSrtp()` and overrides 
  `supportsSrtp()`.

## 2.0.6

This release makes the stack robust against malformed messages from the network, and fixes calls that were left without 
audio. An update is recommended for everything reachable from the internet.

### Security
- **Malformed SIP messages** (#39): A single packet announcing a huge `Content-Length` could stop the SIP stack from 
  receiving anything. Such messages are rejected now.
- **Malformed audio packets** (#40): A single RTP packet with invalid lengths could end the audio of a call, or play parts 
  of an earlier packet. Such packets are ignored now.
- **TCP connections** (#41): A failure while handling one connection no longer prevents the server from accepting others.

### Bug fixes
- **Calls without audio** (#30): Calls had no audio, if the remote party gave the address or the bandwidth for the audio only, 
  instead of for the whole session.
- **Calls without a common codec** (#30): The media is rejected properly, instead of failing with an exception.
- **Option `no-offer`** (#18): Calling with this option failed with a `NullPointerException`.
- **Key presses (DTMF)** (#34): Key presses sent in `INFO` messages were lost or reported wrongly for some phones, depending 
  on the formatting of the message.
- **Registration** (#33): The allowed methods are also announced when registering.
- **Calls through some providers** (#38): Outgoing calls failed with a `NullPointerException` when they were answered.
- **RTP and RTCP packets** (#42, #43): Setting a padding, and reading a compound packet from a buffer work now.
- **Port of a TCP server** (#46): A server started with an arbitrary free port reports the port it actually uses.

### Upgrade hints
- A SIP message received over TCP or TLS must have a `Content-Length` header, as required by RFC 3261. The connection is closed 
  otherwise.
- The size of such a message is limited. Use the new option `--max-message-size` to change the limit.

## 2.0.5

- The library no longer brings the logging implementation `tinylog` with it, which could conflict with the one of your 
  application (#35). **Upgrade hint:** To keep `tinylog`, add it to the dependencies of your application.

## 2.0.4

- Boolean options accept `yes`/`no`, `true`/`false` and `1`/`0`.
- The configuration file is also searched in the current directory.
- Tones are converted to the audio format required by the call.
- **Upgrade hint:** The option `--user` was renamed to `--sip-user`.

## 2.0.3

- Fixed a failure on hosts without IPv6 (#28).
- Fixed determining whether a SIP address uses IPv4 or IPv6 (#27).
- Added methods to `SipURI` for reading header fields that contain SIP addresses.

## 2.0.2

- The scheduler can be implemented with unlimited parallelism (#26).

## 2.0.1

- Fixed the initialization of the media agent, which came too late (#24).
- Fixed a failure, if the library is not built with Maven (#25).
- The source code is published with the library.
