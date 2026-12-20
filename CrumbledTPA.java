import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

public class CrumbledTPA extends Plugin {

	
	private final Logger log = Logger.getLogger("Minecraft");
	
	private String author = "CrumbledHam";
	private String plugin = "CrumbledTPA";
	private String version = "v0.1";
	
	private boolean doCooldown;
	private boolean noMovement;
	private int cooldown;
	private int timeoutCooldown;
	
	private final Map<String, Long> playerTimeout = new HashMap<String, Long>();
	private final Map<String, Request> requests = new HashMap<String, Request>();
	private final Map<String, ActiveCooldown> cooldowns = new ConcurrentHashMap<String, ActiveCooldown>();
	private ScheduledExecutorService timer;
	
	@Override
	public void disable() {
		
		timer.shutdownNow();
		cooldowns.clear();
		requests.clear();
		playerTimeout.clear();
		
		log.info(plugin + " " + version + " by " + author + " has been disabled!");
		
	}

	@Override
	public void enable() {
		PropertiesFile properties = new PropertiesFile("CrumbledTPA.properties");
		try {
			
			doCooldown = properties.getBoolean("Cooldown", true);
			noMovement = properties.getBoolean("NoMovement", false);
			cooldown = properties.getInt("CooldownTime", 5);
			timeoutCooldown = properties.getInt("CommandTimeout", 5);
			
		}catch (Exception e) {
			log.severe("Exception while trying to read from CrumbledTPA.properties " + e);
		}
		
		
		timer = Executors.newSingleThreadScheduledExecutor();
		
		log.info(plugin + " " + version + " by " + author + " has been enabled!");
		
		
	}
	
	@Override
	public void initialize() {
		
		PluginListener listener = new CrumbledTPAListener();
		etc.getLoader().addListener(PluginLoader.Hook.COMMAND, listener, this, PluginListener.Priority.MEDIUM);
		etc.getLoader().addListener(PluginLoader.Hook.DISCONNECT,listener,this,PluginListener.Priority.MEDIUM);
		etc.getLoader().addListener(PluginLoader.Hook.PLAYER_MOVE,listener,this,PluginListener.Priority.MEDIUM);
		
		
	}
	
	public void addRequest(String target, String requester) {
		
		Player player = etc.getServer().getPlayer(requester);
		Player onlinePlayer = etc.getServer().getPlayer(target);
		
		if(target.equalsIgnoreCase(requester)) {
			player.sendMessage(Colors.Blue + "[Teleport] " + Colors.Red + "You cannot tp to yourself");
			return;
		}
		
		if(onlinePlayer != null) {
			
			Long timeout = playerTimeout.get(requester);
			
			if(timeout != null) {
				if(!(System.currentTimeMillis() >= timeout)) {
					double waitTime = (timeout - System.currentTimeMillis()) / 1000.0;
					player.sendMessage(Colors.Blue + "[Teleport] " + Colors.Red + "Wait " + waitTime + " seconds.");
					return;
				}else {
					playerTimeout.remove(requester);
				}
			}
			
			playerTimeout.put(requester, System.currentTimeMillis() + timeoutCooldown * 1000l);
			
			
			requests.put(target.toLowerCase(), new Request(requester, System.currentTimeMillis() + 10000L));
			player.sendMessage(Colors.Blue + "[Teleport] " + Colors.Gold + "TP request sent to " + Colors.White + target + Colors.Gold + "." );
			onlinePlayer.sendMessage(Colors.Blue + "[Teleport] " + Colors.White + player.getName() + Colors.Gold + " sent you a TPA request");
			onlinePlayer.sendMessage(Colors.Blue + "[Teleport] " + Colors.Gold + "You have 10 seconds to accept. /tpaccept");
			
		}else {
			player.sendMessage(Colors.Blue + "[Teleport] "+ Colors.Red+ "Could not find " + Colors.White + target + Colors.Red + "!");
		}
	}
	
	public void acceptRequest(String accepter) {
		
		Request request = requests.remove(accepter.toLowerCase()) ;
		
		Player player = etc.getServer().getPlayer(accepter);
		
		if(request == null) {
			player.sendMessage(Colors.Blue + "[Teleport] "+ Colors.Red + "You have no requests!");
			return;
		}
		
		Player requester = etc.getServer().getPlayer(request.requester);
		
		if(requester != null) {
			if(!(request.expiresAt <= System.currentTimeMillis())) {
				
				player.sendMessage(Colors.Blue + "[Teleport] " + Colors.Gold + "Request accepted!");
				if(!doCooldown) {

					requester.sendMessage(Colors.Blue + "[Teleport] " + Colors.Green + "Teleporting...");
					requester.teleportTo(player.getLocation());
				}else {
					startTeleport(requester.getName(), player.getLocation(), player.getName());
				}
				
			}else {
				
				player.sendMessage(Colors.Blue + "[Teleport] "+ Colors.Red + "Request has expired!");
			}
			
		}else {
			
			player.sendMessage(Colors.Blue + "[Teleport] "+ Colors.Red + "Player has left the game!");
		}
		
		
	}
	
	public void removeRequest(String player) {
		requests.remove(player.toLowerCase());
	}
	
	public void startTeleport(String name, Location location, String label) {
		Player player = etc.getServer().getPlayer(name);
		
		if(player == null) {
			return;
		}
		
		ActiveCooldown oldCooldown = cooldowns.get(name);
		if(oldCooldown != null) {
			oldCooldown.task.cancel(false);
			player.sendMessage(Colors.Blue + "[Teleport] " + Colors.Green + "Old teleport cancelled");
		}
		
		ActiveCooldown newCooldown = new ActiveCooldown(name, location, label);
		
		cooldowns.put(name, newCooldown);
		
		
		player.sendMessage(Colors.Blue + "[Teleport] " + Colors.Green + "Teleporting to " + Colors.White + label + Colors.Green + " in " +Colors.Yellow + cooldown);
		
		newCooldown.task = timer.schedule(()->countdown(name, newCooldown), 1, TimeUnit.SECONDS);
	}
	
	private void countdown(String key, ActiveCooldown cooldown) {
		if(cooldowns.get(key) != cooldown) {
			return;
		}
		
		cooldown.countdown--;
		
		if(cooldown.countdown <= 0) {
			cooldowns.remove(key);
			
			etc.getServer().addToServerQueue(()->{
				Player player = etc.getServer().getPlayer(cooldown.player);
				
				if(player == null) {
					return;
				}
				
				player.sendMessage(Colors.Blue + "[Teleport] " + Colors.Green + "Teleporting...");
				player.teleportTo(cooldown.location);
			});
		}else {
			int remaining = cooldown.countdown;
			etc.getServer().addToServerQueue(()->{
				if(cooldowns.get(key) != cooldown) {
					return;
				}else {
					Player player = etc.getServer().getPlayer(cooldown.player);
					
					if(player == null) {
						return;
					}
					
					player.sendMessage(Colors.Blue + "[Teleport] " + Colors.Yellow + remaining);
				}
			});
			
			cooldown.task = timer.schedule(()->countdown(key, cooldown), 1, TimeUnit.SECONDS);
		}
	}
	
	public void moved(String name) {
		Player player = etc.getServer().getPlayer(name);
		
		if(player == null) {
			return;
		}
		
		ActiveCooldown cooldown = cooldowns.remove(name);
		
		if(cooldown == null) {
			return;
		}
		
		player.sendMessage(Colors.Blue + "[Teleport] " + Colors.Green + "You moved, teleport cancelled!");
		
		if(cooldown.task != null) {
			cooldown.task.cancel(false);
		}	
		
	}
	
	public void disconnected(String name) {
		ActiveCooldown cooldown = cooldowns.remove(name);
		if(cooldown == null) {
			return;
		}
		
		if(cooldown.task != null) {
			cooldown.task.cancel(false);
		}
	}
	
	public class CrumbledTPAListener extends PluginListener{
		
		@Override
		public boolean onCommand(Player player, String[] split) {
			
			if(split[0].equalsIgnoreCase("/tpa") && player.canUseCommand("/tpa")) {
				if(split.length == 2) {
					addRequest(split[1], player.getName());
					return true;
				
				}else {
					player.sendMessage(Colors.Red + "/tpa {player}");
				}
				return true;
			}else if(split[0].equalsIgnoreCase("/tpaccept") && player.canUseCommand("/tpaccept")) {
				acceptRequest(player.getName());
				return true;
			}
			return false;
		}
		
		@Override
		public void onPlayerMove(Player player, Location from, Location to) {
			if(noMovement) {
				if(from.x != to.x || from.y != to.y || from.z != to.z) {
					String name = player.getName();
					moved(name);
				}
			}
		}
		
		@Override
		public void onDisconnect(Player player) {
			disconnected(player.getName());
		}
	}
	
	private class Request{
		final String requester;
		final long expiresAt;
		
		public Request(String requester, long expiresAt) {
			this.requester = requester;
			this.expiresAt = expiresAt;
			
		}
	}
	private class ActiveCooldown{
		final String player;
		final Location location;
		final String label;
		int countdown = cooldown;
		ScheduledFuture<?> task;
		
		public ActiveCooldown(String player, Location location, String label) {
			this.player = player;
			this.location = location;
			this.label = label;
		}
	}
}


