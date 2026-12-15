# Runs the hub without a console window and shows a tray icon.
# Start from the repo root via start-server.bat.

$ErrorActionPreference = "Continue"
Add-Type -AssemblyName System.Windows.Forms
Add-Type -AssemblyName System.Drawing

Add-Type -Namespace Native -Name Win32Show -MemberDefinition @"
[System.Runtime.InteropServices.DllImport("kernel32.dll")]
public static extern System.IntPtr GetConsoleWindow();
[System.Runtime.InteropServices.DllImport("user32.dll")]
public static extern bool ShowWindow(System.IntPtr hWnd, int nCmdShow);
"@

# Log from C#. A PowerShell handler on the child process output kills this host
# (exit code 2) as soon as uvicorn writes its first line, so the tray vanishes
# and the server loses its parent on the first launch.
Add-Type -TypeDefinition @"
using System;
using System.Diagnostics;
using System.IO;
using System.Text;
public static class HubLog {
    static StreamWriter writer;
    static readonly object gate = new object();
    public static void Open(string path) {
        string dir = Path.GetDirectoryName(path);
        if (!string.IsNullOrEmpty(dir)) Directory.CreateDirectory(dir);
        writer = new StreamWriter(path, true, new UTF8Encoding(false));
        writer.AutoFlush = true;
    }
    public static void Line(string line) {
        if (writer == null || string.IsNullOrEmpty(line)) return;
        lock (gate) {
            try { writer.WriteLine(line); } catch { }
        }
    }
    public static void Attach(Process proc) {
        DataReceivedEventHandler handler = delegate(object sender, DataReceivedEventArgs e) { Line(e.Data); };
        proc.OutputDataReceived += handler;
        proc.ErrorDataReceived += handler;
    }
    public static void Close() {
        lock (gate) {
            if (writer != null) {
                try { writer.Dispose(); } catch { }
                writer = null;
            }
        }
    }
}
"@

$Root = Split-Path -Parent $PSScriptRoot
$ServerDir = Join-Path $Root "server"
$Python = Join-Path $ServerDir ".venv\Scripts\python.exe"
$Log = Join-Path $ServerDir "data\server.log"

function Write-Log([string]$Line) {
    if ([string]::IsNullOrEmpty($Line)) { return }
    [HubLog]::Line($Line)
}

function New-HubIcon {
    $size = 64
    $scale = $size / 108.0
    $bmp = New-Object System.Drawing.Bitmap $size, $size
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $rust = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(255, 154, 59, 18))
    $cream = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(255, 244, 239, 230))
    $ink = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(255, 28, 25, 20))
    try {
        $g.FillRectangle($rust, 0, 0, $size, $size)
        $roof = [System.Drawing.PointF[]]@(
            (New-Object System.Drawing.PointF -ArgumentList ([single](28 * $scale)), ([single](70 * $scale))),
            (New-Object System.Drawing.PointF -ArgumentList ([single](54 * $scale)), ([single](32 * $scale))),
            (New-Object System.Drawing.PointF -ArgumentList ([single](80 * $scale)), ([single](70 * $scale)))
        )
        $g.FillPolygon($cream, $roof)
        $g.FillRectangle($ink, ([single](46 * $scale)), ([single](70 * $scale)), ([single](16 * $scale)), ([single](12 * $scale)))
        $handle = $bmp.GetHicon()
        $icon = [System.Drawing.Icon]::FromHandle($handle)
        return $icon.Clone()
    } finally {
        $g.Dispose()
        $rust.Dispose()
        $cream.Dispose()
        $ink.Dispose()
        $bmp.Dispose()
    }
}

function Hide-Console {
    $hwnd = [Native.Win32Show]::GetConsoleWindow()
    if ($hwnd -ne [IntPtr]::Zero) {
        [Native.Win32Show]::ShowWindow($hwnd, 0) | Out-Null
    }
}

try {
    if (-not (Test-Path -LiteralPath $Python)) {
        [System.Windows.Forms.MessageBox]::Show(
            "Нет server\.venv. Сначала запустите scripts\install-server.bat",
            "GorHomeHub"
        ) | Out-Null
        exit 1
    }

    $mutex = New-Object System.Threading.Mutex($false, "Local\GorHomeHubServerTray")
    try {
        $owned = $mutex.WaitOne(0, $false)
    } catch [System.Threading.AbandonedMutexException] {
        $owned = $true
    }
    if (-not $owned) { exit 0 }

    [HubLog]::Open($Log)
    $script:Stopping = $false
    $script:Restarting = $false

    function Start-HubServer {
        $psi = New-Object System.Diagnostics.ProcessStartInfo
        $psi.FileName = $Python
        $psi.Arguments = "-m uvicorn app.main:app --host 0.0.0.0 --port 8000"
        $psi.WorkingDirectory = $ServerDir
        $psi.UseShellExecute = $false
        $psi.CreateNoWindow = $true
        $psi.RedirectStandardOutput = $true
        $psi.RedirectStandardError = $true
        $psi.RedirectStandardInput = $true
        $script:proc = New-Object System.Diagnostics.Process
        $script:proc.StartInfo = $psi
        [HubLog]::Attach($script:proc)
        [void]$script:proc.Start()
        # Keep stdin open. Closing it makes uvicorn treat the console as gone and exit.
        $script:procIn = $script:proc.StandardInput
        $script:proc.BeginOutputReadLine()
        $script:proc.BeginErrorReadLine()
        Write-Log ("---- " + (Get-Date -Format "yyyy-MM-dd HH:mm:ss") + " started pid $($script:proc.Id) ----")
    }

    $listener = Get-NetTCPConnection -LocalPort 8000 -State Listen -ErrorAction SilentlyContinue |
        Select-Object -First 1
    if ($listener) {
        $owner = Get-CimInstance Win32_Process -Filter "ProcessId=$($listener.OwningProcess)"
        $adopt = $owner
        if ($owner.ParentProcessId) {
            $parent = Get-CimInstance Win32_Process -Filter "ProcessId=$($owner.ParentProcessId)" -ErrorAction SilentlyContinue
            if ($parent -and $parent.Name -eq "python.exe") { $adopt = $parent }
        }
        $script:proc = Get-Process -Id $adopt.ProcessId -ErrorAction SilentlyContinue
        Write-Log ("---- " + (Get-Date -Format "yyyy-MM-dd HH:mm:ss") + " attached pid $($adopt.ProcessId) ----")
    } else {
        Start-HubServer
    }

    $notify = New-Object System.Windows.Forms.NotifyIcon
    $notify.Icon = New-HubIcon
    $notify.Text = "GorHomeHub"
    $notify.Visible = $true

    $menu = New-Object System.Windows.Forms.ContextMenuStrip
    [void]$menu.Items.Add("Открыть в браузере").Add_Click({ Start-Process "http://127.0.0.1:8000" })
    [void]$menu.Items.Add("Открыть лог").Add_Click({
        if (Test-Path -LiteralPath $Log) { Start-Process -FilePath notepad.exe -ArgumentList "`"$Log`"" }
    })

    function Stop-Hub {
        if ($script:Stopping) { return }
        $script:Stopping = $true
        try {
            if ($script:proc -and -not $script:proc.HasExited) {
                & taskkill.exe /PID $script:proc.Id /T /F | Out-Null
            }
        } catch {}
        Write-Log ("---- " + (Get-Date -Format "yyyy-MM-dd HH:mm:ss") + " stopped ----")
        $notify.Visible = $false
        $notify.Dispose()
        [HubLog]::Close()
        try { $mutex.ReleaseMutex() | Out-Null } catch {}
        $mutex.Dispose()
        if ($script:form) { $script:form.Close() }
    }

    function Restart-Hub {
        if ($script:Stopping -or $script:Restarting) { return }
        $script:Restarting = $true
        try {
            if ($script:proc -and -not $script:proc.HasExited) {
                & taskkill.exe /PID $script:proc.Id /T /F | Out-Null
            }
            $deadline = (Get-Date).AddSeconds(8)
            while ((Get-Date) -lt $deadline) {
                $busy = Get-NetTCPConnection -LocalPort 8000 -State Listen -ErrorAction SilentlyContinue
                if (-not $busy) { break }
                Start-Sleep -Milliseconds 200
            }
            Start-HubServer
            $notify.Text = "GorHomeHub"
            $notify.ShowBalloonTip(2000, "GorHomeHub", "Сервер перезапущен", "Info")
        } catch {
            Write-Log ("ERROR restart " + $_.Exception.Message)
            $notify.ShowBalloonTip(4000, "GorHomeHub", "Не удалось перезапустить. См. лог", "Error")
        } finally {
            $script:Restarting = $false
        }
    }

    [void]$menu.Items.Add("Перезагрузить").Add_Click({ Restart-Hub })
    [void]$menu.Items.Add("Остановить").Add_Click({ Stop-Hub })
    $notify.ContextMenuStrip = $menu
    $notify.Add_DoubleClick({ Start-Process "http://127.0.0.1:8000" })

    $script:announced = $false
    $timer = New-Object System.Windows.Forms.Timer
    $timer.Interval = 1000
    $timer.Add_Tick({
        try {
            if (-not $script:announced) {
                $script:announced = $true
                $notify.ShowBalloonTip(2500, "GorHomeHub", "Сервер в трее: http://127.0.0.1:8000", "Info")
            }
            if (-not $script:Stopping -and -not $script:Restarting -and $script:proc -and $script:proc.HasExited) {
                $notify.Text = "GorHomeHub stopped"
                $code = $script:proc.ExitCode
                $notify.ShowBalloonTip(4000, "GorHomeHub", "Сервер остановился (код $code). См. server\data\server.log", "Error")
                $script:Stopping = $true
            }
        } catch {}
    })
    $timer.Start()

    $script:form = New-Object System.Windows.Forms.Form
    $script:form.ShowInTaskbar = $false
    $script:form.FormBorderStyle = "FixedToolWindow"
    $script:form.Opacity = 0
    $script:form.Add_Shown({ Hide-Console; $script:form.Hide() })
    [System.Windows.Forms.Application]::Run($script:form)
} catch {
    $message = $_.Exception.Message
    try { Write-Log ("ERROR " + $message) } catch {}
    try {
        [System.Windows.Forms.MessageBox]::Show($message, "GorHomeHub") | Out-Null
    } catch {}
    exit 1
}
