const {app,BrowserWindow}=require('electron');
app.whenReady().then(()=>{const w=new BrowserWindow({width:1000,height:700,backgroundColor:'#000',autoHideMenuBar:true});w.loadFile('index.html')});
app.on('window-all-closed',()=>app.quit());
