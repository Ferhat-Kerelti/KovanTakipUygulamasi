# Kovan Takip — Cloud Firestore Güvenlik Kuralları Canlı Doğrulama Test Paketi (Windows PowerShell)
# app/google-services.json üzerinden proje bilgilerini okur (hiçbir anahtar koda gömülmez).
param(
    [string]$JsonOut = ""
)

$ErrorActionPreference = "Stop"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$repoRoot = Split-Path -Parent $PSScriptRoot
$gsPath = Join-Path $repoRoot "app\google-services.json"
if (-not (Test-Path $gsPath)) {
    throw "google-services.json bulunamadı: $gsPath"
}

$gs = Get-Content $gsPath -Raw -Encoding UTF8 | ConvertFrom-Json
$projectId = $gs.project_info.project_id
$apiKey = $gs.client[0].api_key[0].current_key

function Invoke-ApiJson {
    param(
        [string]$Method,
        [string]$Url,
        [hashtable]$Body = $null,
        [string]$IdToken = $null
    )
    $headers = @{ "Content-Type" = "application/json; charset=utf-8" }
    if ($IdToken) {
        $headers["Authorization"] = "Bearer $IdToken"
    }
    $bodyBytes = $null
    if ($null -ne $Body) {
        $json = $Body | ConvertTo-Json -Depth 12 -Compress
        $bodyBytes = [System.Text.Encoding]::UTF8.GetBytes($json)
    }
    try {
        $params = @{
            Uri             = $Url
            Method          = $Method
            Headers         = $headers
            UseBasicParsing = $true
            TimeoutSec      = 20
        }
        if ($null -ne $bodyBytes) {
            $params["Body"] = $bodyBytes
        }
        $resp = Invoke-WebRequest @params
        $parsed = if ($resp.Content) { $resp.Content | ConvertFrom-Json } else { @{} }
        return @{ Status = [int]$resp.StatusCode; Data = $parsed }
    }
    catch [System.Net.WebException] {
        $webResp = $_.Exception.Response
        if ($null -ne $webResp) {
            $code = [int]$webResp.StatusCode
            $reader = New-Object System.IO.StreamReader($webResp.GetResponseStream())
            $errText = $reader.ReadToEnd()
            $reader.Close()
            return @{ Status = $code; Data = $errText }
        }
        throw
    }
}

function New-TestUser {
    param([string]$Email, [string]$Password)
    $url = "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$apiKey"
    $res = Invoke-ApiJson -Method "POST" -Url $url -Body @{
        email             = $Email
        password          = $Password
        returnSecureToken = $true
    }
    if ($res.Status -ne 200) {
        throw "Test kullanıcısı oluşturulamadı ($($res.Status)): $($res.Data)"
    }
    return @{ Uid = $res.Data.localId; Token = $res.Data.idToken }
}

function Remove-TestUser {
    param([string]$IdToken)
    $url = "https://identitytoolkit.googleapis.com/v1/accounts:delete?key=$apiKey"
    Invoke-ApiJson -Method "POST" -Url $url -Body @{ idToken = $IdToken } | Out-Null
}

function Get-DocUrl {
    param([string]$DocPath)
    $clean = $DocPath.TrimStart("/")
    return "https://firestore.googleapis.com/v1/projects/$projectId/databases/(default)/documents/$clean"
}

function New-KovanPayload {
    param([string]$Uid, [string]$KovanId, [string]$Name = "Guvenlik Test Kovani", [int]$Cerceve = 8)
    return @{
        fields = @{
            kovan_id        = @{ stringValue = $KovanId }
            user_id         = @{ stringValue = $Uid }
            kovan_no_adi    = @{ stringValue = $Name }
            cerceve_sayisi  = @{ integerValue = "$Cerceve" }
            maks_cerceve    = @{ integerValue = "10" }
            ana_ari_var_mi  = @{ booleanValue = $true }
            hastalik_var_mi = @{ booleanValue = $false }
        }
    }
}

function New-BakimPayload {
    param([string]$Uid, [string]$KovanId, [string]$KayitId)
    $nowMs = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
    return @{
        fields = @{
            kayit_id        = @{ stringValue = $KayitId }
            kovan_id        = @{ stringValue = $KovanId }
            user_id         = @{ stringValue = $Uid }
            cerceve_sayisi  = @{ integerValue = "8" }
            ana_ari_durumu  = @{ booleanValue = $true }
            hastalik_durumu = @{ booleanValue = $false }
            ogul_durumu     = @{ booleanValue = $false }
            bakim_tarihi    = @{ integerValue = "$nowMs" }
        }
    }
}

$ts = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
$password = "KvnSec!${ts}Aa"
$userA = $null
$userB = $null
$results = New-Object System.Collections.ArrayList

function Add-TestResult {
    param([string]$Id, [string]$Title, [int]$Expected, [int]$Actual, [string]$Detail)
    $passed = ($Actual -eq $Expected)
    $item = [PSCustomObject]@{
        id       = $Id
        title    = $Title
        expected = $Expected
        actual   = $Actual
        passed   = $passed
        detail   = $Detail
    }
    [void]$results.Add($item)
    $tag = if ($passed) { "PASS" } else { "FAIL" }
    Write-Output "[$tag] $Id | $Title | beklenen=$Expected, gercek=$Actual ($Detail)"
}

Write-Output "=== Cloud Firestore Güvenlik Kuralları Canlı Testi ($projectId) ==="

try {
    $userA = New-TestUser -Email "sec_audit_a_$ts@kovantakip-test.local" -Password $password
    $userB = New-TestUser -Email "sec_audit_b_$ts@kovantakip-test.local" -Password $password
    Write-Output "Geçici izole test hesapları oluşturuldu: UserA=$($userA.Uid.Substring(0,8))..., UserB=$($userB.Uid.Substring(0,8))..."
    Write-Output ""

    $hiveId = "sec_hive_$ts"
    $bakimId = "sec_bakim_$ts"
    $hivePath = "users/$($userA.Uid)/kovanlar/$hiveId"
    $bakimPath = "$hivePath/bakim_kayitlari/$bakimId"

    # T01: Oturumsuz READ -> 403
    $r = Invoke-ApiJson -Method "GET" -Url (Get-DocUrl $hivePath)
    Add-TestResult "T01" "Oturumsuz kullanıcı kovan okuma (READ)" 403 $r.Status "PERMISSION_DENIED"

    # T02: Oturumsuz WRITE -> 403
    $r = Invoke-ApiJson -Method "PATCH" -Url (Get-DocUrl $hivePath) -Body (New-KovanPayload $userA.Uid $hiveId)
    Add-TestResult "T02" "Oturumsuz kullanıcı kovan yazma (WRITE)" 403 $r.Status "PERMISSION_DENIED"

    # T03: Sahip (User A) CREATE -> 200
    $r = Invoke-ApiJson -Method "PATCH" -Url (Get-DocUrl $hivePath) -Body (New-KovanPayload $userA.Uid $hiveId) -IdToken $userA.Token
    Add-TestResult "T03" "Sahip (Kullanıcı A) kendi kovanını oluşturma (CREATE)" 200 $r.Status "Owner-Only izinli"

    # T04: Sahip (User A) READ -> 200
    $r = Invoke-ApiJson -Method "GET" -Url (Get-DocUrl $hivePath) -IdToken $userA.Token
    Add-TestResult "T04" "Sahip (Kullanıcı A) kendi kovanını okuma (READ)" 200 $r.Status "Owner-Only izinli"

    # T05: Sahip (User A) Bakım Kaydı CREATE -> 200
    $r = Invoke-ApiJson -Method "PATCH" -Url (Get-DocUrl $bakimPath) -Body (New-BakimPayload $userA.Uid $hiveId $bakimId) -IdToken $userA.Token
    Add-TestResult "T05" "Sahip (Kullanıcı A) kendi bakım kaydını oluşturma" 200 $r.Status "Owner-Only izinli"

    # T06: User B -> User A kovan READ -> 403
    $r = Invoke-ApiJson -Method "GET" -Url (Get-DocUrl $hivePath) -IdToken $userB.Token
    Add-TestResult "T06" "Kullanıcı B -> Kullanıcı A'nın kovanını okuma (Cross-User READ)" 403 $r.Status "İzinsiz okuma reddi"

    # T07: User B -> User A kovan UPDATE -> 403
    $r = Invoke-ApiJson -Method "PATCH" -Url (Get-DocUrl $hivePath) -Body (New-KovanPayload $userA.Uid $hiveId "Yetkisiz Degisiklik") -IdToken $userB.Token
    Add-TestResult "T07" "Kullanıcı B -> Kullanıcı A'nın kovanını değiştirme (Cross-User UPDATE)" 403 $r.Status "İzinsiz değişiklik reddi"

    # T08: User B -> User A kovan DELETE -> 403
    $r = Invoke-ApiJson -Method "DELETE" -Url (Get-DocUrl $hivePath) -IdToken $userB.Token
    Add-TestResult "T08" "Kullanıcı B -> Kullanıcı A'nın kovanını silme (Cross-User DELETE)" 403 $r.Status "İzinsiz silme reddi"

    # T09: User B -> User A bakım kaydı READ/WRITE/DELETE -> 403
    $rR = Invoke-ApiJson -Method "GET" -Url (Get-DocUrl $bakimPath) -IdToken $userB.Token
    $rW = Invoke-ApiJson -Method "PATCH" -Url (Get-DocUrl $bakimPath) -Body (New-BakimPayload $userA.Uid $hiveId $bakimId) -IdToken $userB.Token
    $rD = Invoke-ApiJson -Method "DELETE" -Url (Get-DocUrl $bakimPath) -IdToken $userB.Token
    $allDenied = if ($rR.Status -eq 403 -and $rW.Status -eq 403 -and $rD.Status -eq 403) { 403 } else { 500 }
    Add-TestResult "T09" "Kullanıcı B -> Kullanıcı A bakım kaydı okuma/yazma/silme" 403 $allDenied "READ=$($rR.Status), WRITE=$($rW.Status), DELETE=$($rD.Status)"

    # T10: Şema doğrulama (negatif çerçeve sayısı) -> 403
    $r = Invoke-ApiJson -Method "PATCH" -Url (Get-DocUrl $hivePath) -Body (New-KovanPayload $userA.Uid $hiveId "Bozuk Kovan" -5) -IdToken $userA.Token
    Add-TestResult "T10" "Şema doğrulaması (negatif çerçeve sayısı reddi)" 403 $r.Status "isValidKovan kuralı"

    # T11: Deny-by-Default tanımsız koleksiyon -> 403
    $unauthPath = "tanimsiz_koleksiyon/doc_$ts"
    $uR = Invoke-ApiJson -Method "GET" -Url (Get-DocUrl $unauthPath) -IdToken $userA.Token
    $uW = Invoke-ApiJson -Method "PATCH" -Url (Get-DocUrl $unauthPath) -Body @{ fields = @{ test = @{ stringValue = "x" } } } -IdToken $userA.Token
    $denyOk = if ($uR.Status -eq 403 -and $uW.Status -eq 403) { 403 } else { 500 }
    Add-TestResult "T11" "Deny-by-Default tanımsız koleksiyon erişim reddi" 403 $denyOk "READ=$($uR.Status), WRITE=$($uW.Status)"

    # T12: Sahip (User A) kendi belgelerini silme -> 200
    $dB = Invoke-ApiJson -Method "DELETE" -Url (Get-DocUrl $bakimPath) -IdToken $userA.Token
    $dK = Invoke-ApiJson -Method "DELETE" -Url (Get-DocUrl $hivePath) -IdToken $userA.Token
    $delOk = if ($dB.Status -eq 200 -and $dK.Status -eq 200) { 200 } else { 500 }
    Add-TestResult "T12" "Sahip (Kullanıcı A) kendi kayıtlarını silme (DELETE)" 200 $delOk "bakim=$($dB.Status), kovan=$($dK.Status)"
}
finally {
    if ($null -ne $userA) { Remove-TestUser -IdToken $userA.Token }
    if ($null -ne $userB) { Remove-TestUser -IdToken $userB.Token }
    Write-Output ""
    Write-Output "Geçici test hesapları ve test belgeleri temizlendi."
}

$passedCount = ($results | Where-Object { $_.passed }).Count
$totalCount = $results.Count
Write-Output ""
Write-Output "SONUÇ: $passedCount/$totalCount güvenlik testi BAŞARILI."

if ($JsonOut) {
    $summary = [PSCustomObject]@{
        project_id = $projectId
        timestamp  = (Get-Date -Format "yyyy-MM-dd HH:mm:ss")
        passed     = $passedCount
        total      = $totalCount
        results    = $results
    }
    $summary | ConvertTo-Json -Depth 6 | Set-Content -Path $JsonOut -Encoding UTF8
}

if ($passedCount -ne $totalCount) { exit 1 }
exit 0
