# iCraft: the Windows media controls (B21, 0.9.1).
#
# Windows lists every app that plays media (Spotify, a browser tab, the Media Player, ...) in its "System Media
# Transport Controls" (SMTC), the same panel the media keys and the volume pop-up use. Java cannot reach SMTC, but
# Windows PowerShell 5.1 (powershell.exe, part of every Windows 10 and 11) can. So the mod starts this script once,
# hidden, and talks to it through its input and output: one request per line in, the answer lines out.
#
# Protocol (UTF-8, fields separated by a TAB, with \\, \t, \r and \n escaped inside a field):
#   request:  <seq> <command> <arg>...
#   answers:  <seq> app <id> <name> <title> <artist> <album> <status> <position> <length> <canSeek> <canNext> <canPrevious>
#             <seq> end ok <result>      or      <seq> end error <message>
#   at start: 0 end ready <PowerShell version>   or   0 end error <message>
# The script ends when its input closes (the game has closed) or on "quit".
#
# By hand, to check what Windows reports (no game needed):
#   powershell -NoProfile -ExecutionPolicy Bypass -File .\windows-media.ps1 -Probe
#   powershell -NoProfile -ExecutionPolicy Bypass -File .\windows-media.ps1 -Probe -Action playpause -Id Spotify.exe
# Actions: playpause, play, pause, next, previous, seek (-Arg seconds, e.g. 10 or -10), cover (-Arg file), open (-Arg uri)

param(
    [switch]$Probe,
    [string]$Action = '',
    [string]$Id = '',
    [string]$Arg = ''
)

$ErrorActionPreference = 'Stop'
$Invariant = [Globalization.CultureInfo]::InvariantCulture
$MaxCoverBytes = 2MB

# ---- the protocol's text helpers ----

function Escape-Field([string]$s) {
    if ($null -eq $s) { return '' }
    return $s.Replace('\', '\\').Replace("`t", '\t').Replace("`r", '\r').Replace("`n", '\n')
}

function Unescape-Field([string]$s) {
    if ($s.IndexOf('\') -lt 0) { return $s }
    $sb = New-Object System.Text.StringBuilder
    for ($i = 0; $i -lt $s.Length; $i++) {
        $c = [string]$s[$i]
        if ($c -eq '\' -and $i + 1 -lt $s.Length) {
            $i++
            switch -CaseSensitive ([string]$s[$i]) {
                't' { [void]$sb.Append("`t") }
                'r' { [void]$sb.Append("`r") }
                'n' { [void]$sb.Append("`n") }
                default { [void]$sb.Append([string]$s[$i]) }
            }
        } else {
            [void]$sb.Append($c)
        }
    }
    return $sb.ToString()
}

function Send-Line([string]$seq, [string[]]$fields) {
    $parts = New-Object System.Collections.Generic.List[string]
    $parts.Add($seq)
    foreach ($f in $fields) { $parts.Add((Escape-Field $f)) }
    [Console]::Out.WriteLine([string]::Join("`t", $parts))
    [Console]::Out.Flush()
}

# a number as the mod reads it: a dot, never the comma of a German Windows
function Format-Number([double]$d) {
    return $d.ToString('0.###', $Invariant)
}

function Format-Flag([bool]$b) {
    if ($b) { return '1' } else { return '0' }
}

# ---- WinRT: the types and waiting for their answers ----

# Windows answers most questions later ("async"); AsTask turns such an answer into a .NET task we can wait for.
$AsTaskGeneric = $null

function Await($operation, [Type]$resultType) {
    $task = $AsTaskGeneric.MakeGenericMethod($resultType).Invoke($null, @($operation))
    if (-not $task.Wait(5000)) { throw 'Windows did not answer within 5 s' }
    return $task.Result
}

$SessionManager = $null
$MediaProperties = $null
$StreamWithType = $null
$InputStreamType = $null
$DataReaderType = $null
$AsStreamForRead = $null
$Manager = $null

function Initialize-Media {
    if ($PSVersionTable.PSVersion.Major -ge 6) {
        throw "needs Windows PowerShell 5.1 (powershell.exe), not PowerShell $($PSVersionTable.PSVersion)"
    }
    Add-Type -AssemblyName System.Runtime.WindowsRuntime
    $script:AsTaskGeneric = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
        $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and
        $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'
    })[0]
    $script:SessionManager = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager,Windows.Media.Control,ContentType=WindowsRuntime]
    $script:MediaProperties = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties,Windows.Media.Control,ContentType=WindowsRuntime]
    $script:StreamWithType = [Windows.Storage.Streams.IRandomAccessStreamWithContentType,Windows.Storage.Streams,ContentType=WindowsRuntime]
    $script:InputStreamType = [Windows.Storage.Streams.IInputStream,Windows.Storage.Streams,ContentType=WindowsRuntime]
    $script:DataReaderType = [Windows.Storage.Streams.DataReader,Windows.Storage.Streams,ContentType=WindowsRuntime]
    $script:AsStreamForRead = [System.IO.WindowsRuntimeStreamExtensions].GetMethod('AsStreamForRead', [Type[]]@($script:InputStreamType))
    try {
        $null = [Windows.ApplicationModel.AppInfo,Windows.ApplicationModel,ContentType=WindowsRuntime]
    } catch {
        # older Windows 10: no app names from Windows, the ids are shown instead
    }
    $script:Manager = Await ($SessionManager::RequestAsync()) $SessionManager
}

# ---- the apps ----

# id -> session, from the last look; the buttons find their app here
$Sessions = @{}
$Names = @{}

# Every session, keyed by its id: the app's id from Windows (e.g. "Spotify.exe", "Chrome"); a second session of the
# same app (another browser tab) gets "#2", and so on. Ordered like Windows lists them.
function Get-Sessions {
    $found = [ordered]@{}
    $count = @{}
    foreach ($s in $Manager.GetSessions()) {
        $aumid = [string]$s.SourceAppUserModelId
        if (-not $aumid) { $aumid = 'app' }
        $n = 1 + [int]$count[$aumid]
        $count[$aumid] = $n
        if ($n -eq 1) { $key = $aumid } else { $key = "$aumid#$n" }
        $found[$key] = $s
    }
    $script:Sessions = $found
    return $found
}

# The name Windows shows for the app ("Spotify"); without one, the id without ".exe"
function Get-AppName([string]$aumid) {
    if ($Names.ContainsKey($aumid)) { return $Names[$aumid] }
    $name = ''
    try {
        $info = [Windows.ApplicationModel.AppInfo]::GetFromAppUserModelId($aumid)
        if ($null -ne $info) { $name = [string]$info.DisplayInfo.DisplayName }
    } catch {
        # a desktop app Windows has no entry for
    }
    if (-not $name) { $name = $aumid -replace '\.exe$', '' }
    $Names[$aumid] = $name
    return $name
}

# Where the track is now and how long it is (-1 = unknown). Windows gives the position at the moment the app last
# reported it (Spotify does that rarely), so while it plays the time since then is added.
function Get-Timeline($session, [string]$status) {
    $t = $session.GetTimelineProperties()
    $start = $t.StartTime.TotalSeconds
    $length = $t.EndTime.TotalSeconds - $start
    $position = $t.Position.TotalSeconds - $start
    if ($status -eq 'Playing' -and $t.LastUpdatedTime.Year -gt 2000) {
        $since = ([DateTimeOffset]::Now - $t.LastUpdatedTime).TotalSeconds
        if ($since -gt 0) { $position += $since }
    }
    if ($position -lt 0) { $position = 0 }
    if ($length -le 0) { $length = -1 } elseif ($position -gt $length) { $position = $length }
    return @($position, $length, $start)
}

# One app as the fields of an "app" line
function Get-AppFields([string]$key, $session) {
    $aumid = $key -replace '#\d+$', ''
    $title = ''; $artist = ''; $album = ''
    try {
        $props = Await ($session.TryGetMediaPropertiesAsync()) $MediaProperties
        if ($null -ne $props) {
            $title = [string]$props.Title
            $artist = [string]$props.Artist
            $album = [string]$props.AlbumTitle
        }
    } catch {
        # some apps refuse while they change tracks: no texts this time
    }
    $info = $session.GetPlaybackInfo()
    $status = [string]$info.PlaybackStatus # Closed, Opened, Changing, Stopped, Playing, Paused
    $controls = $info.Controls
    $timeline = Get-Timeline $session $status
    return @($key, (Get-AppName $aumid), $title.Trim(), $artist.Trim(), $album.Trim(), $status,
        (Format-Number $timeline[0]), (Format-Number $timeline[1]),
        (Format-Flag $controls.IsPlaybackPositionEnabled), (Format-Flag $controls.IsNextEnabled),
        (Format-Flag $controls.IsPreviousEnabled))
}

function Find-Session([string]$key) {
    if (-not $Sessions.Contains($key)) { $null = Get-Sessions }
    if (-not $Sessions.Contains($key)) { throw "no app $key" }
    return $Sessions[$key]
}

# ---- the buttons ----

function Invoke-Button($session, [string]$name) {
    switch ($name) {
        'playpause' { $op = $session.TryTogglePlayPauseAsync() }
        'play'      { $op = $session.TryPlayAsync() }
        'pause'     { $op = $session.TryPauseAsync() }
        'next'      { $op = $session.TrySkipNextAsync() }
        'previous'  { $op = $session.TrySkipPreviousAsync() }
        default     { throw "unknown button $name" }
    }
    return [bool](Await $op ([bool]))
}

# To this second of the track; past the end it goes on to the next track (like MPRIS on Linux)
function Set-TrackPosition($session, [double]$seconds) {
    $status = [string]$session.GetPlaybackInfo().PlaybackStatus
    $timeline = Get-Timeline $session $status
    $target = [Math]::Max(0.0, $seconds)
    if ($timeline[1] -gt 0 -and $target -ge $timeline[1]) { return Invoke-Button $session 'next' }
    $ticks = [long](($timeline[2] + $target) * 10000000) # 100 ns steps
    return [bool](Await ($session.TryChangePlaybackPositionAsync($ticks)) ([bool]))
}

function Move-TrackPosition($session, [double]$offset) {
    $status = [string]$session.GetPlaybackInfo().PlaybackStatus
    $timeline = Get-Timeline $session $status
    return Set-TrackPosition $session ($timeline[0] + $offset)
}

# Which way the last cover was read ("stream" or "reader"); the probe prints it
$CoverRoute = ''

# Writes the cover into this file (first as .part, then renamed, so the game never reads half a picture).
# Returns "ok", or "none" when the app has no cover. PowerShell 5.1 sees Windows' stream only as a bare COM object:
# it cannot call Dispose on it, nor pass it where a Windows stream type is expected (both found in the probes). .NET
# reflection can (Await passes such objects the same way), so the stream is handed over with MethodInfo.Invoke: the
# first way wraps it in a .NET stream (closing that closes Windows' stream too), the second reads it with Windows'
# DataReader.
function Save-Cover($session, [string]$path) {
    $props = Await ($session.TryGetMediaPropertiesAsync()) $MediaProperties
    if ($null -eq $props -or $null -eq $props.Thumbnail) { return 'none' }
    $part = "$path.part"
    try {
        try {
            $total = Read-CoverAsStream $props.Thumbnail $part
            $script:CoverRoute = 'stream'
        } catch {
            if ($_.Exception.Message -like '*2 MiB*') { throw }
            $total = Read-CoverWithReader $props.Thumbnail $part # a fresh stream from the start
            $script:CoverRoute = 'reader'
        }
        if ($total -le 0) { return 'none' }
        Move-Item -LiteralPath $part -Destination $path -Force
        return 'ok'
    } finally {
        if (Test-Path -LiteralPath $part) { Remove-Item -LiteralPath $part -Force }
    }
}

# Copies the picture through a .NET stream, at most 2 MiB; returns the number of bytes
function Read-CoverAsStream($thumbnail, [string]$part) {
    $stream = Await ($thumbnail.OpenReadAsync()) $StreamWithType
    $in = $AsStreamForRead.Invoke($null, @($stream))
    try {
        $out = [System.IO.File]::Create($part)
        try {
            $buffer = New-Object byte[] 65536
            $total = 0
            while (($n = $in.Read($buffer, 0, $buffer.Length)) -gt 0) {
                $total += $n
                if ($total -gt $MaxCoverBytes) { throw 'cover larger than 2 MiB' }
                $out.Write($buffer, 0, $n)
            }
            return $total
        } finally {
            $out.Dispose()
        }
    } finally {
        $in.Dispose()
    }
}

# The same with Windows' DataReader (left to the garbage collector, since Dispose cannot be called on it either)
function Read-CoverWithReader($thumbnail, [string]$part) {
    $stream = Await ($thumbnail.OpenReadAsync()) $StreamWithType
    $reader = $DataReaderType.GetConstructor([Type[]]@($InputStreamType)).Invoke(@($stream))
    $loaded = [uint32](Await ($reader.LoadAsync([uint32]($MaxCoverBytes + 1))) ([uint32]))
    if ($loaded -gt $MaxCoverBytes) { throw 'cover larger than 2 MiB' }
    if ($loaded -eq 0) { return 0 }
    $bytes = New-Object byte[] $loaded
    $reader.ReadBytes($bytes)
    [System.IO.File]::WriteAllBytes($part, $bytes)
    return [int]$loaded
}

# Opens an address the way a double-click would (spotify:playlist:..., https://...). Only spotify:, http: and https:,
# because a double-click on file: or another program's address can start a program.
function Open-Address([string]$uri) {
    if ($uri -notmatch '^(spotify|https?):\S+$') { throw 'only spotify:, http: and https: addresses are opened' }
    Start-Process -FilePath $uri
    return 'ok'
}

# ---- by hand: -Probe ----

function Write-Apps {
    $found = Get-Sessions
    if ($found.Count -eq 0) {
        Write-Host '  (no app reports media to Windows right now)'
        return
    }
    foreach ($key in @($found.Keys)) {
        try {
            $f = Get-AppFields $key $found[$key]
        } catch {
            Write-Host "  $key | (could not be read: $($_.Exception.Message))"
            continue
        }
        $buttons = @()
        if ($f[8] -eq '1') { $buttons += 'seek' }
        if ($f[9] -eq '1') { $buttons += 'next' }
        if ($f[10] -eq '1') { $buttons += 'previous' }
        Write-Host ("  {0} | {1} | {2} | {3} | {4} | {5} | {6} / {7} s | {8}" -f $f[0], $f[1], $f[5], $f[2], $f[3], $f[4],
            $f[6], $f[7], ($buttons -join ' '))
    }
}

function Invoke-Probe {
    Write-Host "iCraft Windows media probe, PowerShell $($PSVersionTable.PSVersion)"
    $clock = [Diagnostics.Stopwatch]::StartNew()
    Initialize-Media
    Write-Host ("Ready in {0:0.00} s" -f $clock.Elapsed.TotalSeconds)
    Write-Host 'Apps (id | name | status | title | artist | album | position / length | buttons):'
    Write-Apps
    if (-not $Action) { return }
    $found = Get-Sessions
    if ($found.Count -eq 0) { throw 'no app to press a button on' }
    # by hand a part of the id is enough ("spotify" finds "SpotifyAB.SpotifyMusic_...!Spotify"); without -Id the first app
    $key = @($found.Keys)[0]
    if ($Id) {
        $key = $Id
        if (-not $found.Contains($Id)) {
            $match = @($found.Keys | Where-Object { $_ -like "*$Id*" })
            if ($match.Count -gt 0) { $key = $match[0] }
        }
    }
    $session = Find-Session $key
    switch ($Action) {
        'seek'  { $result = Move-TrackPosition $session ([double]::Parse($Arg, $Invariant)) }
        'cover' {
            $file = $Arg
            if (-not $file) { $file = Join-Path $env:TEMP 'icraft-cover.img' }
            $result = Save-Cover $session $file
            if ($result -eq 'ok') { $result = "ok via $CoverRoute, $((Get-Item -LiteralPath $file).Length) bytes in $file" }
        }
        'open'  { $result = Open-Address $Arg }
        default { $result = Invoke-Button $session $Action }
    }
    Write-Host "$Action on $key -> $result"
    Start-Sleep -Milliseconds 1000
    Write-Host 'One second later:'
    Write-Apps
}

# ---- for the game: requests in, answers out ----

function Invoke-Request([string]$seq, [string]$command, [string[]]$a) {
    switch ($command) {
        'poll' {
            $found = Get-Sessions
            foreach ($key in @($found.Keys)) {
                try {
                    Send-Line $seq (@('app') + (Get-AppFields $key $found[$key]))
                } catch {
                    # an app that is just closing: left out this time
                }
            }
            return ''
        }
        'seek'     { return [string](Move-TrackPosition (Find-Session $a[0]) ([double]::Parse($a[1], $Invariant))) }
        'position' { return [string](Set-TrackPosition (Find-Session $a[0]) ([double]::Parse($a[1], $Invariant))) }
        'cover'    { return Save-Cover (Find-Session $a[0]) $a[1] }
        'open'     { return Open-Address $a[0] }
        'quit'     { return '' }
        default    { return [string](Invoke-Button (Find-Session $a[0]) $command) }
    }
}

function Invoke-Server {
    $utf8 = New-Object System.Text.UTF8Encoding($false)
    [Console]::InputEncoding = $utf8
    [Console]::OutputEncoding = $utf8
    try {
        Initialize-Media
    } catch {
        Send-Line '0' @('end', 'error', $_.Exception.Message)
        exit 1
    }
    Send-Line '0' @('end', 'ready', [string]$PSVersionTable.PSVersion)
    while ($true) {
        $line = [Console]::In.ReadLine()
        if ($null -eq $line) { break } # the game has closed
        if (-not $line) { continue }
        $parts = $line.Split("`t")
        $seq = $parts[0]
        $command = ''
        if ($parts.Length -gt 1) { $command = $parts[1] }
        $a = @()
        for ($i = 2; $i -lt $parts.Length; $i++) { $a += (Unescape-Field $parts[$i]) }
        try {
            $result = Invoke-Request $seq $command $a
            Send-Line $seq @('end', 'ok', [string]$result)
        } catch {
            Send-Line $seq @('end', 'error', $_.Exception.Message)
        }
        if ($command -eq 'quit') { break }
    }
}

if ($Probe) {
    try {
        Invoke-Probe
    } catch {
        Write-Host "Failed: $($_.Exception.Message)"
        exit 1
    }
} else {
    Invoke-Server
}
