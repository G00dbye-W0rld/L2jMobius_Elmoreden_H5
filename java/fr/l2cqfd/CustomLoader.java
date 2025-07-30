package fr.l2cqfd;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import fr.l2cqfd.rumor.RumorHolder;

public class CustomLoader {

	private static final Logger _log = LoggerFactory.getLogger(CustomLoader.class);
	private static boolean _init = false;

	
	public static void initCustom(){
		if(_init)
			return;
		
		_log.info("-- Restoring Custom Rumors");
		RumorHolder.getInstance().restore();
		
		//not need atm
	}
	
	public static void reloadConfig()
	{
		//CustomConfig.load();
	}
}
