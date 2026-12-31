# Run interactively in Windows PowerShell. No service, settings changes or installation.
[CmdletBinding()]
param(
    [string]$Address,
    [switch]$CheckOnly,
    [string]$OutputDirectory = (Join-Path $env:USERPROFILE 'Downloads')
)
$ErrorActionPreference = 'Stop'
if (!(Test-Path -LiteralPath $OutputDirectory -PathType Container)) { throw 'Choose an existing -OutputDirectory.' }
$OutputDirectory = (Resolve-Path -LiteralPath $OutputDirectory).Path
if (-not ('SanzLocalInvitation' -as [type])) {
    # Read the public certificate of our own local listener. Always abort the TLS probe
    # before authentication. Windows still requires the invitation password and consent.
    Add-Type -TypeDefinition @'
using System;
using System.Net.Sockets;
using System.Net.Security;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
public class SanzLocalInvitation {
 public static string Pin(string address, int port) {
   string sha=null;
   using (var c=new TcpClient(address,port)){
    c.SendTimeout=4000; c.ReceiveTimeout=4000;
    using(var s=c.GetStream()){
     byte[] req={3,0,0,19,14,224,0,0,0,0,0,1,0,8,0,1,0,0,0};
     s.Write(req,0,req.Length);
     byte[] res=new byte[19];
     for(int i=0;i<19;){int n=s.Read(res,i,19-i);if(n<=0)throw new Exception("No RDP confirmation");i+=n;}
     if(res[11]!=2 || res[15]!=1) throw new Exception("No TLS negotiation");
     using(var tls=new SslStream(s,false,delegate(object o,X509Certificate cert,X509Chain ch,SslPolicyErrors err){
        if(cert!=null)using(var h=SHA256.Create())sha=BitConverter.ToString(h.ComputeHash(cert.GetRawCertData())).Replace("-","").ToLowerInvariant();
        return false;
     })){
       try{tls.AuthenticateAsClient("localhost");}catch(System.Security.Authentication.AuthenticationException){}
     }
    }
   }
   if(sha==null)throw new Exception("No certificate");
   return sha;
 }
}
'@
}

function Test-SanzLanAddress([string]$Ip) {
    return $Ip -match '^(10\.\d+|172\.(1[6-9]|2\d|3[01])|192\.168)\.\d+\.\d+$' -and $Ip -notmatch '\.(0|255)$'
}
function New-SanzEnvelope([string]$Ip, [string]$Pin, [byte[]]$Bytes) {
    if (!(Test-SanzLanAddress $Ip) -or $Pin -cnotmatch '^[0-9a-f]{64}$' -or
        $Bytes.Length -lt 128 -or $Bytes.Length -gt 65536) { throw 'Invalid local invitation.' }
    [ordered]@{ version=1; ip=$Ip; sha256=$Pin; invitation=[Convert]::ToBase64String($Bytes) } | ConvertTo-Json -Compress
}

$token = [guid]::NewGuid().ToString('N')
$ticket = Join-Path $env:TEMP "sanz-$token.msrcIncident"
$output = Join-Path $OutputDirectory "SANZ-$token.sanzpc"
$msra = $null
try {
    # Omit the optional password. MSRA displays its own temporary password in the PC window.
    $msra = Start-Process -FilePath "$env:SystemRoot\System32\msra.exe" -ArgumentList '/saveasfile',('"' + $ticket + '"') -PassThru -WindowStyle Normal
    for ($i=0; $i -lt 100; $i++) {
        if ($msra.HasExited) { throw 'Windows Remote Assistance closed.' }
        if ((Test-Path -LiteralPath $ticket) -and (Get-Item -LiteralPath $ticket).Length -ge 128) { break }
        Start-Sleep -Milliseconds 200
    }
    if (!(Test-Path -LiteralPath $ticket)) { throw 'Windows did not create an invitation.' }
    $listeners = @(Get-NetTCPConnection -State Listen -OwningProcess $msra.Id | Where-Object {
        (Test-SanzLanAddress $_.LocalAddress) -and (!$Address -or $_.LocalAddress -eq $Address)
    })
    if (!$Address -and $listeners.Count -gt 1) {
        $defaultIPs = @(Get-NetIPConfiguration | Where-Object { $_.IPv4DefaultGateway } |
            ForEach-Object { $_.IPv4Address.IPAddress })
        $listeners = @($listeners | Where-Object { $_.LocalAddress -in $defaultIPs })
    }
    if ($listeners.Count -ne 1) { throw 'Choose one local LAN interface with -Address and retry.' }
    $endpoint = $listeners[0]
    $ip = $endpoint.LocalAddress
    if ($msra.HasExited -or !(Get-NetIPAddress -AddressFamily IPv4 -IPAddress $ip)) { throw 'Expected local MSRA address.' }
    $pin = [SanzLocalInvitation]::Pin($ip, $endpoint.LocalPort)
    if ($msra.HasExited -or !(Get-NetTCPConnection -LocalAddress $ip -LocalPort $endpoint.LocalPort -OwningProcess $msra.Id -State Listen)) {
        throw 'Local MSRA session changed.'
    }
    $json = New-SanzEnvelope $ip $pin ([IO.File]::ReadAllBytes($ticket))
    if ($CheckOnly) {
        $check = $json | ConvertFrom-Json
        if ($check.version -ne 1 -or $check.ip -ne $ip -or $check.sha256 -cne $pin -or
            [Convert]::FromBase64String($check.invitation).Length -ne (Get-Item -LiteralPath $ticket).Length) {
            throw 'Invitation round trip failed.'
        }
        Write-Host 'Local invitation and certificate verified. No invitation exported.'
        return
    }
    [IO.File]::WriteAllText($output, $json, [Text.UTF8Encoding]::new($false))
    Remove-Item -LiteralPath $ticket -Force
    Write-Host "Copy to your phone by USB    $output"
    Write-Host "Match the phone display      $ip    $($pin.Substring(0,12))"
    Write-Host 'Read the temporary password in Windows Remote Assistance. Only allow SANZ-Gemma.'
    Write-Host 'Close Remote Assistance when finished. Delete the phone copy after use.'
    $msra.WaitForExit()
} finally {
    if ($msra -and !$msra.HasExited) {
        [void]$msra.CloseMainWindow()
        if ($CheckOnly -and !$msra.WaitForExit(3000)) { $msra.Kill() }
    }
    foreach ($tempFile in @($ticket,$output)) {
        if (Test-Path -LiteralPath $tempFile -PathType Leaf) { Remove-Item -LiteralPath $tempFile -Force }
    }
}
