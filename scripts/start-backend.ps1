$ErrorActionPreference = "Stop"
Get-Content "F:\ERP\.env" | ForEach-Object {
  $line = $_.Trim()
  if ($line -and -not $line.StartsWith("#") -and $line.Contains("=")) {
    $idx = $line.IndexOf("=")
    $k = $line.Substring(0, $idx).Trim()
    $v = $line.Substring($idx + 1).Trim()
    [System.Environment]::SetEnvironmentVariable($k, $v, "Process")
  }
}
$env:JAVA_HOME = "F:\mingli-tools\jdk\jdk-17.0.21.1+2"
$profile = if ($env:SPRING_PROFILES_ACTIVE) { $env:SPRING_PROFILES_ACTIVE } else { "prod" }
$dbUrl = if ($env:DB_URL) { $env:DB_URL } else { "jdbc:mysql://127.0.0.1:3308/smart_erp?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=true" }
& "$env:JAVA_HOME\bin\java.exe" -jar "F:\ERP\runtime\smart-erp-backend.jar" --spring.profiles.active=$profile --server.port=18080 --spring.datasource.url="$dbUrl" --spring.datasource.username=smart_erp_user
