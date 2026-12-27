; Lists OpenWeb in Windows' "Default apps" as a web browser.
!macro customInstall
  WriteRegStr SHCTX "Software\Classes\OpenWebURL" "" "OpenWeb URL"
  WriteRegStr SHCTX "Software\Classes\OpenWebURL" "URL Protocol" ""
  WriteRegStr SHCTX "Software\Classes\OpenWebURL\DefaultIcon" "" "$INSTDIR\${APP_EXECUTABLE_FILENAME},0"
  WriteRegStr SHCTX "Software\Classes\OpenWebURL\shell\open\command" "" '"$INSTDIR\${APP_EXECUTABLE_FILENAME}" "%1"'
  WriteRegStr SHCTX "Software\Clients\StartMenuInternet\OpenWeb" "" "OpenWeb"
  WriteRegStr SHCTX "Software\Clients\StartMenuInternet\OpenWeb\shell\open\command" "" '"$INSTDIR\${APP_EXECUTABLE_FILENAME}"'
  WriteRegStr SHCTX "Software\Clients\StartMenuInternet\OpenWeb\Capabilities" "ApplicationName" "OpenWeb"
  WriteRegStr SHCTX "Software\Clients\StartMenuInternet\OpenWeb\Capabilities" "ApplicationDescription" "OpenWeb browser"
  WriteRegStr SHCTX "Software\Clients\StartMenuInternet\OpenWeb\Capabilities\URLAssociations" "http" "OpenWebURL"
  WriteRegStr SHCTX "Software\Clients\StartMenuInternet\OpenWeb\Capabilities\URLAssociations" "https" "OpenWebURL"
  WriteRegStr SHCTX "Software\RegisteredApplications" "OpenWeb" "Software\Clients\StartMenuInternet\OpenWeb\Capabilities"
!macroend
!macro customUnInstall
  DeleteRegKey SHCTX "Software\Classes\OpenWebURL"
  DeleteRegKey SHCTX "Software\Clients\StartMenuInternet\OpenWeb"
  DeleteRegValue SHCTX "Software\RegisteredApplications" "OpenWeb"
!macroend
